# SIM Number Probe

A minimal native Android app with one **Start** button. It reproduces the SIM, default mobile-data, and phone-number lookup sequence decoded from **Canara ai1Pe v1.0.14** (`com.canarabhim.upiapp.mobility`, the app in the Google Drive `.apks`) and displays each returned value. It does not change SIM or mobile-data settings.

## Exact sequence from the Drive app's DEX

Decoded from `amkush.zip` (`classes.dex`–`classes5.dex`) on `main`:

1. `SimUtil` (`Lx5/SBHbah;`, exposed to React Native by `Lx5/SHrY;`):
   - `isSimSupport()` → `TelephonyManager.getSimState()` (compared against `SIM_STATE_READY`).
   - `isDualSim()` → `SubscriptionManager.from(context).getActiveSubscriptionInfoCount() > 1`.
   - `getSIMOperators()` → `SubscriptionManager.from(context).getActiveSubscriptionInfoList()`, sorted by `getSimSlotIndex()`, then for each `SubscriptionInfo` a JSON object:
     - `slotId` = `getSimSlotIndex()`
     - `subscriptionId` = `getSubscriptionId()`
     - `displayName` = `getDisplayName()`
     - `carrierName` = `getCarrierName()`
     - `phoneNumber` = **`SubscriptionInfo.getNumber()`**
     - `iccId` = `getIccId()`, or `"Not_Available"` if empty
2. Default-data SIM selection (OTPless SDK: `LS3/T2HsDiR;`, `LK3/DSr15W3;`, `LQ3/SHrY;`):
   - `SubscriptionManager.getDefaultDataSubscriptionId()`
   - `SubscriptionManager.getSlotIndex(subId)` on API 29+, or `getActiveSubscriptionInfo(subId).getSimSlotIndex()` below API 29
   - `TelephonyManager.createForSubscriptionId(subId)` → `getNetworkOperator()`, `getSimOperator()`, `getNetworkOperatorName()`, `getSimOperatorName()`, `getNetworkCountryIso()`, `getSimCountryIso()`, `isDataEnabled()`
   - `ConnectivityManager.getAllNetworks()` / `getNetworkCapabilities()` for `TRANSPORT_CELLULAR`
3. The phone number comes **only** from `SubscriptionInfo.getNumber()`. No `TelephonyManager.getLine1Number()`, `SubscriptionManager.getPhoneNumber()`, `READ_PHONE_NUMBERS`, or `READ_SMS` exists anywhere in those DEX files. The app's permission strings include `READ_PHONE_STATE`, `SEND_SMS`, `RECEIVE_SMS`, `CALL_PHONE`, etc.

## Additions in this probe (clearly separated at runtime)

- Requests `READ_PHONE_NUMBERS` on Android 12+ in addition to `READ_PHONE_STATE`. Android 11+ (API 30+) returns `""` from `SubscriptionInfo.getNumber()` for apps targeting API 30+ without `READ_PHONE_NUMBERS` (or `READ_SMS` / carrier privileges / default-SMS role), so the Drive app's exact permission set is insufficient on modern Android.
- After printing the exact Drive-app sequence and `getSIMOperators()` JSON, prints extra read-only diagnostics (`getPhoneNumber(subId)`, `CARRIER`/`UICC`/`IMS` sources on API 33+, `TelephonyManager.getLine1Number()`).

## Important limitation

Even with the right permissions, `getNumber()` reads the SIM's `EF_MSISDN` (or a carrier-published number). Many carriers — including Safaricom in Kenya — leave `EF_MSISDN` blank, so both apps return empty. The Drive app also bundles OTPless and Bureau OneTapLogin SDKs, which obtain/verify the subscriber's number through carrier network auth and SMS/OTP instead of reading it from the SIM. The app displays the real result instead of inventing a number.

## CI APK artifact

The workflow at `.github/workflows/build-apk.yml` builds the debug APK on GitHub Actions and uploads it as the `sim-number-probe-debug-apk` artifact.

## Local build

With Java 17 and an Android SDK installed:

```sh
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
