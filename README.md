# SIM Number Probe

A minimal native Android app with one **Start** button. It reads Android's SIM subscription information and displays each returned value. It does not change SIM or mobile-data settings.

## Exact sequence used by Start

1. Request `android.permission.READ_PHONE_STATE` and (on Android 12+) `android.permission.READ_PHONE_NUMBERS` if they have not already been granted.
2. Call `SubscriptionManager.from(context).getActiveSubscriptionInfoList()`.
   - Android returns a `List<SubscriptionInfo>` or `null`.
3. Call `SubscriptionManager.getDefaultDataSubscriptionId()`.
   - Android returns the default mobile-data subscription ID as an integer.
4. For each active `SubscriptionInfo`, read and display:
   - `getSubscriptionId()`
   - `getSimSlotIndex()`
   - `getCarrierName()`
   - `getDisplayName()`
5. Find the active subscription whose `getSubscriptionId()` equals the default data subscription ID.
6. Call `getNumber()` on that matching `SubscriptionInfo`.
   - Android returns a phone-number `String`, which may be empty.
7. If empty, probe the other public APIs (`SubscriptionManager.getPhoneNumber(subId)`,
   the `CARRIER`/`UICC`/`IMS` sources on Android 13+, and `TelephonyManager.getLine1Number()`).
8. Display the returned number, or explain why no number is available.

This standalone native app uses the Android APIs directly; it does not reproduce the inspected app's React Native JSON bridge.

## CI APK artifact

The workflow at `.github/workflows/build-apk.yml` builds the debug APK on GitHub Actions and uploads it as the `sim-number-probe-debug-apk` artifact.

After pushing to `main`, open **Actions → Build APK → the completed run → Artifacts → sim-number-probe-debug-apk**.

## Local build

With Java 17 and an Android SDK installed:

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Important limitation

Starting with Android 11 (API 30), `SubscriptionInfo.getNumber()` returns an empty string for apps targeting API 30+ unless they hold `READ_PHONE_NUMBERS` (or `READ_SMS`, `READ_PRIVILEGED_PHONE_STATE`, carrier privileges, or the default SMS role) — `READ_PHONE_STATE` alone is not enough. This app now requests both permissions.

Even with the right permissions, the number comes from the SIM's `EF_MSISDN` field (or a number the carrier publishes to Android). Many carriers — including Safaricom in Kenya — leave `EF_MSISDN` blank, so every public Android API may still return empty. In that case the number only exists in the carrier's network and can be seen via the carrier's USSD "my number" service (e.g. dialing `*100#`) or SMS verification, not through a normal third-party Android API. The app displays that result instead of inventing a number.
