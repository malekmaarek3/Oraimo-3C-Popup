# Oraimo 3C Popup (Open Source • Zero Background Service)

Lightweight, 100% open-source, offline Android companion popup for **oraimo FreePods 3C** (and Jieli `JL_SPP` / RCSP TWS earbuds) on Android 12–15 (tested on Samsung One UI 7 / Galaxy A36).

![Oraimo 3C Popup Preview](assets/preview.png)

## ✨ Features
- **0% Background Service / 0% Persistent Notification:** Uses Android's native `CompanionDeviceService` + `ACL_CONNECTED` / `ACL_DISCONNECTED` triggers — the OS wakes the app only when your earbuds connect or disconnect.
- **Real Live `L` / `R` / `Case` Battery Levels:** Implements the verified Jieli RCSP `E1 (SAFER+)` authentication handshake over `JL_SPP` (`00001101` / `fe010000-1234-5678-abcd-00805f9b34fb`) and decodes live `0xC2` TWS battery packets directly from the earbuds (with automatic HFP fallback).
- **Single-Earbud Highlighting:** Lights up only the active earbud (`L` or `R`) when using one bud, dimming the inactive one.
- **3D Case Open & Close Animations:** Plays smooth 24fps 3D case-opening animations on connect (Black & White variants) and 3D case-closing animations on disconnect.
- **Deferred Unlock Trigger:** If the earbuds connect while your phone is locked, the popup waits for `ACTION_USER_PRESENT` and plays the moment you unlock your screen.
- **100% Offline & Private:** Requests **zero** `INTERNET` permission and has zero third-party SDKs or bloatware.

## 🛠️ Customize for Your Own Earbuds
1. Open [`app/src/main/java/com/oraimopopup/MainActivity.java`](app/src/main/java/com/oraimopopup/MainActivity.java) and replace `TARGET_MAC` with your earbuds' Bluetooth MAC address:
   ```java
   public static final String TARGET_MAC = "08:E4:DF:A2:97:AB";
   public static final String TARGET_NAME = "Oraimo 3C";
   ```
2. Build the signed APK on Windows (no Android Studio or Gradle required):
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\setup-toolchain.ps1
   powershell -ExecutionPolicy Bypass -File .\build-apk.ps1
   ```
   This outputs a ready-to-install, v3-signed `Oraimo3CPopup.apk`.

## 📂 Project Structure
- `app/src/main/java/com/oraimopopup/JieliSppBatteryReader.java` — Jieli RCSP `E1` auth + live `0xC2` (`L` / `R` / `Case`) battery parser
- `app/src/main/java/com/oraimopopup/PopupActivity.java` — Translucent bottom-sheet 3D animated popup
- `app/src/main/java/com/oraimopopup/OraimoCompanionService.java` — Zero-background OS `CompanionDeviceService`
- `app/src/main/java/com/oraimopopup/BluetoothInstantReceiver.java` — Sub-second `ACL_CONNECTED` / `ACL_DISCONNECTED` receiver
- `app/src/main/java/com/oraimopopup/PopupTrigger.java` — Deduplication + locked-screen unlock deferral (`ACTION_USER_PRESENT`)
- `app/src/main/java/com/oraimopopup/MainActivity.java` — Minimal 2-step permissions & color switcher UI

## 📄 License
MIT License — feel free to fork, modify, and adapt for other Jieli-based TWS earbuds!
