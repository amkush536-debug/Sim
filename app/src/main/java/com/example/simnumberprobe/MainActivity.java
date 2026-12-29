package com.example.simnumberprobe;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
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

import java.util.ArrayList;
import java.util.List;

/**
 * A single-purpose Android screen that runs the SIM/mobile-data lookup sequence.
 * It only reads information; it does not change device settings.
 */
public class MainActivity extends Activity {
    private static final int REQUEST_PHONE_PERMISSIONS = 1001;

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
        description.setText(
                "Tap Start to read Android's active SIM subscriptions, select the default "
                        + "mobile-data subscription, and try every public API for its phone number. "
                        + "No settings are changed.");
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
        output.setTextSize(14);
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

    /** API 30+ requires READ_PHONE_NUMBERS (or READ_SMS) in addition to READ_PHONE_STATE
     *  for SubscriptionInfo.getNumber() to return anything. */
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

    /** The read-only SIM lookup sequence, plus public-API fallbacks for the phone number. */
    private void runSequence() {
        appendLog("1. Calling SubscriptionManager.from(context).getActiveSubscriptionInfoList()");
        SubscriptionManager subscriptionManager = SubscriptionManager.from(this);
        List<SubscriptionInfo> subscriptions = subscriptionManager.getActiveSubscriptionInfoList();

        if (subscriptions == null) {
            appendLog("   Android returned null.");
            appendLog("No active SIM subscriptions are available, so no number can be read.");
            return;
        }

        appendLog("   Android returned " + subscriptions.size() + " active subscription(s).");
        if (subscriptions.isEmpty()) {
            appendLog("No active SIM subscriptions are available, so no number can be read.");
            return;
        }

        appendLog("2. Calling SubscriptionManager.getDefaultDataSubscriptionId()");
        int defaultDataId = SubscriptionManager.getDefaultDataSubscriptionId();
        appendLog("   Android returned subscription ID: " + defaultDataId);

        SubscriptionInfo selected = null;
        for (int i = 0; i < subscriptions.size(); i++) {
            SubscriptionInfo info = subscriptions.get(i);
            int subscriptionId = info.getSubscriptionId();
            int slot = info.getSimSlotIndex();
            CharSequence carrier = info.getCarrierName();
            CharSequence displayName = info.getDisplayName();

            appendLog(
                    "   SIM[" + i + "]: subscriptionId=" + subscriptionId
                            + ", slot=" + slot
                            + ", carrier=" + safe(carrier)
                            + ", displayName=" + safe(displayName));

            if (subscriptionId == defaultDataId) {
                selected = info;
            }
        }

        if (defaultDataId == SubscriptionManager.INVALID_SUBSCRIPTION_ID) {
            appendLog("Android returned INVALID_SUBSCRIPTION_ID; no default data SIM is selected.");
            return;
        }

        if (selected == null) {
            appendLog("No active subscription matches the default data subscription ID.");
            appendLog("The phone number cannot be obtained through this exact sequence.");
            return;
        }

        appendLog("3. Matched the default data subscription to SIM slot "
                + selected.getSimSlotIndex());
        appendLog("4. Calling SubscriptionInfo.getNumber() on the matching subscription");
        String number = selected.getNumber();

        if (number == null || number.trim().isEmpty()) {
            appendLog("   Android returned an empty phone number.");
            appendLog("   Checking other public Android APIs for the same subscription...");
            number = tryFallbacks(subscriptionManager, selected, defaultDataId);
        } else {
            appendLog("   Android returned phone number: " + number);
            appendLog("RESULT: " + number);
            return;
        }

        if (number == null || number.trim().isEmpty()) {
            appendLog("No public Android API returned a number for this SIM.");
            appendLog("Most likely the SIM's EF_MSISDN field is blank (common on Safaricom/KE) "
                    + "and the carrier has not supplied a number to Android.");
            appendLog("Android cannot retrieve a carrier-held number without carrier privileges "
                    + "or the carrier's USSD service (e.g. dialing the carrier's 'my number' code).");
        }
    }

    /** Additional public APIs that may expose a number when SubscriptionInfo.getNumber() is empty. */
    private String tryFallbacks(
            SubscriptionManager subscriptionManager, SubscriptionInfo selected, int defaultDataId) {
        String found = null;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                String bySub = subscriptionManager.getPhoneNumber(defaultDataId);
                appendLog("   getPhoneNumber(" + defaultDataId + ") -> " + display(bySub));
                if (hasText(bySub) && found == null) {
                    found = bySub;
                }
            } catch (Exception e) {
                appendLog("   getPhoneNumber(" + defaultDataId + ") threw "
                        + e.getClass().getSimpleName() + ": " + safeMessage(e));
            }

            int[] sources = {
                    SubscriptionManager.PHONE_NUMBER_SOURCE_CARRIER,
                    SubscriptionManager.PHONE_NUMBER_SOURCE_UICC,
                    SubscriptionManager.PHONE_NUMBER_SOURCE_IMS
            };
            String[] names = {"CARRIER", "UICC", "IMS"};
            for (int i = 0; i < sources.length; i++) {
                try {
                    String value = subscriptionManager.getPhoneNumber(defaultDataId, sources[i]);
                    appendLog("   getPhoneNumber(" + defaultDataId + ", " + names[i]
                            + ") -> " + display(value));
                    if (hasText(value) && found == null) {
                        found = value;
                    }
                } catch (Exception e) {
                    appendLog("   getPhoneNumber(..., " + names[i] + ") threw "
                            + e.getClass().getSimpleName() + ": " + safeMessage(e));
                }
            }
        } else {
            appendLog("   getPhoneNumber() requires Android 13 (API 33); skipping.");
        }

        try {
            TelephonyManager telephonyManager =
                    (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (telephonyManager != null) {
                TelephonyManager subTelephony = telephonyManager.createForSubscriptionId(defaultDataId);
                String line1 = subTelephony.getLine1Number();
                appendLog("   TelephonyManager.getLine1Number() -> " + display(line1));
                if (hasText(line1) && found == null) {
                    found = line1;
                }
            }
        } catch (Exception e) {
            appendLog("   TelephonyManager.getLine1Number() threw "
                    + e.getClass().getSimpleName() + ": " + safeMessage(e));
        }

        if (hasText(found)) {
            appendLog("RESULT: " + found);
        }
        return found;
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
