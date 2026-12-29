# SIM Number Probe

A minimal native Android app with one **Start** button. It reads Android's SIM subscription information and displays each returned value. It does not change SIM or mobile-data settings.

## Exact sequence used by Start

1. Request `android.permission.READ_PHONE_STATE` if it has not already been granted.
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
7. Display the returned number, or explain why no number is available.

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

Android and the device/carrier may return an empty phone number because of privacy restrictions or missing SIM data. The app displays that result instead of inventing a number.
