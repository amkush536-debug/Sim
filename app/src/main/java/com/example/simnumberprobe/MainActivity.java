package com.example.simnumberprobe;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * A single-purpose Android screen that runs the SIM/mobile-data lookup sequence.
 * It only reads information; it does not change device settings.
 */
public class MainActivity extends Activity {
    private static final int REQUEST_PHONE_STATE = 1001;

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
                        + "mobile-data subscription, and request its phone number. "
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

    private void onStartClicked() {
        if (running) {
            return;
        }

        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            output.setText("Phone permission is required to read SIM subscription details.");
            requestPermissions(
                    new String[]{Manifest.permission.READ_PHONE_STATE},
                    REQUEST_PHONE_STATE);
            return;
        }

        startSequence();
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PHONE_STATE) {
            return;
        }

        if (grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startSequence();
        } else {
            output.setText(
                    "Permission denied. The sequence cannot read SIM details without phone permission.");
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
                appendLog("Android denied access. Check the phone permission and device restrictions.");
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

    /** The exact read-only sequence performed by the Start button. */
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
            appendLog("This can happen because of device, SIM, carrier, or privacy restrictions.");
        } else {
            appendLog("   Android returned phone number: " + number);
            appendLog("RESULT: " + number);
        }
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
