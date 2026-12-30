package com.example.simnumberprobe;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Bundle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.android.gms.auth.api.identity.GetPhoneNumberHintIntentRequest;
import com.google.android.gms.auth.api.identity.Identity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Reproduces the SIM / mobile-data / phone-number lookup performed by
 * Canara ai1Pe v1.0.14 (com.canarabhim.upiapp.mobility), decoded from its DEX:
 *
 *  - SimUtil (Lx5/SBHbah;): getSimState(), getActiveSubscriptionInfoCount(),
 *      getActiveSubscriptionInfoList() sorted by getSimSlotIndex(), and per-SIM
 *      JSON {slotId, subscriptionId, displayName, carrierName, phoneNumber, iccId}
 *      where phoneNumber = SubscriptionInfo.getNumber().
 *      Exposed to React Native as getSIMOperators() / isSimSupport() on Lx5/SHrY;.
 *  - OTPless SimDetailProvider (LS3/T2HsDiR;, LK3/DSr15W3;, LQ3/SHrY;):
 *      getDefaultDataSubscriptionId(), getSlotIndex(subId) on API 29+ or
 *      getActiveSubscriptionInfo(subId).getSimSlotIndex() below API 29,
 *      TelephonyManager.createForSubscriptionId(subId), operator/country fields,
 *      isDataEnabled(), and cellular transport detection.
 *
 * READ_PHONE_NUMBERS and the clearly-labelled extra diagnostics at the end are
 * additions on top of the original app (see README).
 */
public class MainActivity extends Activity {
    private static final int REQUEST_PHONE_PERMISSIONS = 1001;
    private static final int REQUEST_PHONE_NUMBER_HINT = 2002;

    private Button startButton;
    private TextView output;
    private ScrollView scrollView;
    private boolean running = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(20));
        root.setBackgroundColor(Color.rgb(247, 249, 252));

        TextView title = new TextView(this);
        title.setText("SIM Number Probe");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(Color.rgb(20, 30, 50));
        root.addView(title, layoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0));

        TextView description = new TextView(this);
        description.setText("Canara test");
        description.setTextSize(16);
        description.setTextColor(Color.rgb(45, 55, 70));
        description.setLineSpacing(0, 1.15f);
        root.addView(description, layoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0));

        startButton = new Button(this);
        startButton.setText("Start");
        startButton.setOnClickListener(v -> onStartClicked());
        root.addView(startButton, layoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0));

        output = new TextView(this);
        output.setTypeface(Typeface.MONOSPACE);
        output.setTextSize(13);
        output.setTextColor(Color.rgb(30, 30, 30));
        output.setBackgroundColor(Color.WHITE);
        output.setPadding(dp(12), dp(12), dp(12), dp(12));
        output.setTextIsSelectable(true);
        output.setText("Ready. Android may return an empty phone number for privacy reasons.");

        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.addView(output);
        root.addView(scrollView, layoutParams(0, 1));

        setContentView(root);
    }

    /** API 30+ requires READ_PHONE_NUMBERS in addition to READ_PHONE_STATE for getNumber(). */
    private String[] requiredPermissions() {
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.READ_PHONE_STATE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.READ_PHONE_NUMBERS);
        }
        return permissions.toArray(new String[0]);
    }

    private boolean hasAllPermissions() {
        for (String permission : requiredPermissions()) {
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void onStartClicked() {
        if (running) {
            return;
        }
        if (!hasAllPermissions()) {
            output.setText("Phone permissions are required to read SIM subscription details.");
            requestPermissions(requiredPermissions(), REQUEST_PHONE_PERMISSIONS);
            return;
        }
        startSequence();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PHONE_PERMISSIONS) {
            return;
        }
        if (hasAllPermissions()) {
            startSequence();
        } else {
            output.setText(
                    "Permission denied. Android will return an empty phone number without "
                            + "READ_PHONE_STATE and READ_PHONE_NUMBERS.");
        }
    }

    private void startSequence() {
        if (running) {
            return;
        }
        running = true;
        startButton.setEnabled(false);
        output.setText("");

        Thread worker = new Thread(() -> {
            try {
                runSequence();
            } catch (SecurityException e) {
                appendLog("SecurityException: " + safeMessage(e));
                appendLog("Android denied access. Check the phone permissions and device restrictions.");
            } catch (Exception e) {
                appendLog("Error: " + e.getClass().getSimpleName() + ": " + safeMessage(e));
            } finally {
                runOnUiThread(() -> {
                    running = false;
                    startButton.setEnabled(true);
                });
            }
        }, "sim-number-probe");
        worker.start();
    }

    /** The exact read-only sequence from the Drive app's DEX. */
    private void runSequence() throws Exception {
        appendLog("=== Canara ai1Pe v1.0.14 exact sequence ===");

        TelephonyManager telephonyManager =
                (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        SubscriptionManager subscriptionManager = SubscriptionManager.from(this);

        // 1. isSimSupport() -> SimUtil.fSEDsK(): TelephonyManager.getSimState()
        int simState = telephonyManager.getSimState();
        appendLog("1. TelephonyManager.getSimState() = " + simState + " ("
                + simStateName(simState) + ")");

        // 2. isDualSim() -> SimUtil.jtp6sN(): getActiveSubscriptionInfoCount() > 1
        int simCount = subscriptionManager.getActiveSubscriptionInfoCount();
        appendLog("2. getActiveSubscriptionInfoCount() = " + simCount
                + " (isDualSim=" + (simCount > 1) + ")");

        // 3. getSIMOperators() -> SimUtil.nA6cIaW9(): active subscriptions sorted by slot
        List<SubscriptionInfo> subscriptions =
                subscriptionManager.getActiveSubscriptionInfoList();
        appendLog("3. getActiveSubscriptionInfoList()");
        if (subscriptions == null || subscriptions.isEmpty()) {
            appendLog("   No active subscriptions; SimUtil logs \"Not able to fetch Sim Cards\".");
            return;
        }
        Collections.sort(subscriptions, new Comparator<SubscriptionInfo>() {
            @Override
            public int compare(SubscriptionInfo a, SubscriptionInfo b) {
                return Integer.compare(a.getSimSlotIndex(), b.getSimSlotIndex());
            }
        });
        appendLog("   Sorted by getSimSlotIndex(); " + subscriptions.size() + " subscription(s):");

        JSONArray simOperators = new JSONArray();
        SubscriptionInfo dataSubscription = null;
        for (SubscriptionInfo info : subscriptions) {
            String iccId = info.getIccId();
            String iccValue = (iccId == null || iccId.isEmpty()) ? "Not_Available" : iccId;
            JSONObject item = new JSONObject();
            item.put("slotId", info.getSimSlotIndex());
            item.put("subscriptionId", info.getSubscriptionId());
            item.put("displayName", String.valueOf(info.getDisplayName()));
            item.put("carrierName", String.valueOf(info.getCarrierName()));
            item.put("phoneNumber", info.getNumber());
            item.put("iccId", iccValue);
            simOperators.put(item);
            appendLog("   " + item.toString());
        }
        appendLog("   getSIMOperators() = " + simOperators.toString());

        // 4. Default data subscription (OTPless SimDetailProvider / LK3/DSr15W3)
        int defaultDataId = SubscriptionManager.getDefaultDataSubscriptionId();
        appendLog("4. SubscriptionManager.getDefaultDataSubscriptionId() = " + defaultDataId);
        if (defaultDataId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            appendLog("   INVALID_SUBSCRIPTION_ID; no default data SIM.");
            return;
        }

        int dataSlot = -1;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            dataSlot = SubscriptionManager.getSlotIndex(defaultDataId);
            appendLog("   SubscriptionManager.getSlotIndex(" + defaultDataId + ") = " + dataSlot);
        } else {
            SubscriptionInfo info = subscriptionManager.getActiveSubscriptionInfo(defaultDataId);
            if (info != null) {
                dataSlot = info.getSimSlotIndex();
            }
            appendLog("   getActiveSubscriptionInfo(" + defaultDataId + ").getSimSlotIndex() = "
                    + dataSlot);
        }
        for (SubscriptionInfo info : subscriptions) {
            if (info.getSubscriptionId() == defaultDataId || info.getSimSlotIndex() == dataSlot) {
                dataSubscription = info;
            }
        }

        // 5. TelephonyManager.createForSubscriptionId(defaultDataId) + operator/country fields
        try {
            TelephonyManager dataTelephony =
                    telephonyManager.createForSubscriptionId(defaultDataId);
            appendLog("5. TelephonyManager.createForSubscriptionId(" + defaultDataId + "):");
            appendLog("   getNetworkOperator() = " + safe(dataTelephony.getNetworkOperator()));
            appendLog("   getSimOperator() = " + safe(dataTelephony.getSimOperator()));
            appendLog("   getNetworkOperatorName() = "
                    + safe(dataTelephony.getNetworkOperatorName()));
            appendLog("   getSimOperatorName() = " + safe(dataTelephony.getSimOperatorName()));
            appendLog("   getNetworkCountryIso() = "
                    + safe(dataTelephony.getNetworkCountryIso()));
            appendLog("   getSimCountryIso() = " + safe(dataTelephony.getSimCountryIso()));
            appendLog("   isDataEnabled() = " + dataTelephony.isDataEnabled());
        } catch (Exception e) {
            appendLog("5. createForSubscriptionId failed: "
                    + e.getClass().getSimpleName() + ": " + safeMessage(e));
        }

        // 6. Cellular data check via ConnectivityManager.getAllNetworks()
        appendLog("6. ConnectivityManager cellular transport check:");
        try {
            ConnectivityManager cm =
                    (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            boolean cellular = false;
            if (cm != null) {
                Network[] networks = cm.getAllNetworks();
                for (Network network : networks) {
                    NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                    if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        cellular = true;
                        break;
                    }
                }
            }
            appendLog("   cellular transport active = " + cellular);
        } catch (Exception e) {
            appendLog("   cellular check failed: "
                    + e.getClass().getSimpleName() + ": " + safeMessage(e));
        }

        // 7. getNumber() on the active data subscription
        String number = dataSubscription == null ? null : dataSubscription.getNumber();
        appendLog("7. Active data SIM = slot " + dataSlot
                + ", subscriptionId=" + defaultDataId);
        appendLog("   SubscriptionInfo.getNumber() = " + display(number));

        // Extra diagnostics beyond the Drive app
        appendLog("=== Extra steps ===");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                appendLog("   getPhoneNumber(" + defaultDataId + ") = "
                        + display(subscriptionManager.getPhoneNumber(defaultDataId)));
                int[] sources = {
                        SubscriptionManager.PHONE_NUMBER_SOURCE_CARRIER,
                        SubscriptionManager.PHONE_NUMBER_SOURCE_UICC,
                        SubscriptionManager.PHONE_NUMBER_SOURCE_IMS
                };
                String[] names = {"CARRIER", "UICC", "IMS"};
                for (int i = 0; i < sources.length; i++) {
                    appendLog("   getPhoneNumber(..., " + names[i] + ") = "
                            + display(subscriptionManager.getPhoneNumber(defaultDataId, sources[i])));
                }
            } catch (Exception e) {
                appendLog("   getPhoneNumber threw "
                        + e.getClass().getSimpleName() + ": " + safeMessage(e));
            }
        }
        try {
            appendLog("   TelephonyManager.getLine1Number() = "
                    + display(telephonyManager.getLine1Number()));
        } catch (Exception e) {
            appendLog("   getLine1Number threw "
                    + e.getClass().getSimpleName() + ": " + safeMessage(e));
        }

        if (hasText(number)) {
            appendLog("RESULT (SubscriptionInfo.getNumber()): " + number);
        } else {
            appendLog("RESULT (SubscriptionInfo.getNumber()): <empty>");
        }
        appendLog("Requesting Google Phone Number Hint (same path Canara ai1Pe uses)...");
        runOnUiThread(this::requestPhoneNumberHint);
    }

    /**
     * Canara ai1Pe's real number path: Google Play Services Phone Number Hint
     * (Ly273j/Pgijxnq;, Ly273j/OtmNOzs;, HomeActivity.iHDy). Works on modern
     * Android without READ_PHONE_NUMBERS because Play Services supplies the
     * number associated with the SIM / Google account via a system picker.
     */
    private void requestPhoneNumberHint() {
        try {
            GetPhoneNumberHintIntentRequest request =
                    GetPhoneNumberHintIntentRequest.builder().build();
            Identity.getSignInClient(this)
                    .getPhoneNumberHintIntent(request)
                    .addOnSuccessListener(intent -> {
                        try {
                            startIntentSenderForResult(
                                    intent.getIntentSender(),
                                    REQUEST_PHONE_NUMBER_HINT,
                                    null, 0, 0, 0);
                        } catch (IntentSender.SendIntentException e) {
                            appendLog("   Phone Number Hint picker failed: " + safeMessage(e));
                        }
                    })
                    .addOnFailureListener(e ->
                            appendLog("   Phone Number Hint unavailable: " + safeMessage(e)));
        } catch (Exception e) {
            appendLog("   Phone Number Hint error: "
                    + e.getClass().getSimpleName() + ": " + safeMessage(e));
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PHONE_NUMBER_HINT) {
            return;
        }
        if (resultCode != RESULT_OK || data == null) {
            appendLog("   Phone Number Hint cancelled/no result.");
            return;
        }
        try {
            String hint = Identity.getSignInClient(this).getPhoneNumberFromIntent(data);
            appendLog("   phone_number_hint_result = " + display(hint));
            if (hasText(hint)) {
                appendLog("RESULT (Google Phone Number Hint): " + hint);
            } else {
                appendLog("RESULT (Google Phone Number Hint): <empty>");
            }
        } catch (Exception e) {
            appendLog("   getPhoneNumberFromIntent failed: "
                    + e.getClass().getSimpleName() + ": " + safeMessage(e));
        }
    }

    private static String simStateName(int state) {
        switch (state) {
            case TelephonyManager.SIM_STATE_UNKNOWN: return "SIM_STATE_UNKNOWN";
            case TelephonyManager.SIM_STATE_ABSENT: return "SIM_STATE_ABSENT";
            case TelephonyManager.SIM_STATE_PIN_REQUIRED: return "SIM_STATE_PIN_REQUIRED";
            case TelephonyManager.SIM_STATE_PUK_REQUIRED: return "SIM_STATE_PUK_REQUIRED";
            case TelephonyManager.SIM_STATE_NETWORK_LOCKED: return "SIM_STATE_NETWORK_LOCKED";
            case TelephonyManager.SIM_STATE_READY: return "SIM_STATE_READY";
            case TelephonyManager.SIM_STATE_NOT_READY: return "SIM_STATE_NOT_READY";
            case TelephonyManager.SIM_STATE_PERM_DISABLED: return "SIM_STATE_PERM_DISABLED";
            case TelephonyManager.SIM_STATE_CARD_IO_ERROR: return "SIM_STATE_CARD_IO_ERROR";
            case TelephonyManager.SIM_STATE_CARD_RESTRICTED: return "SIM_STATE_CARD_RESTRICTED";
            default: return "UNKNOWN(" + state + ")";
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.trim().isEmpty();
    }

    private static String display(String value) {
        return hasText(value) ? value : "<empty>";
    }

    private void appendLog(String message) {
        runOnUiThread(() -> {
            output.append(message + "\n");
            scrollView.fullScroll(View.FOCUS_DOWN);
        });
    }

    private LinearLayout.LayoutParams layoutParams(int height, float weight) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, height);
        params.weight = weight;
        params.bottomMargin = dp(14);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static String safe(CharSequence value) {
        return value == null || value.length() == 0 ? "<empty>" : value.toString();
    }

    private static String safeMessage(Exception e) {
        return e.getMessage() == null ? "<no message>" : e.getMessage();
    }
}
