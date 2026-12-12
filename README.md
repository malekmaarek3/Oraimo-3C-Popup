# Bluetooth Earbuds Popup Blueprint (Oraimo 3C Example)

> **Open-source template & method to build a zero-background Android connection popup app for ANY Bluetooth earbuds that don't have a native pop-up** (using **oraimo FreePods 3C** as a full working example).
>
> **قالب وطريقة مفتوحة المصدر لبناء تطبيق Pop-up (بدون تشغيل في الخلفية) لأي سماعة بلوتوث ملهاش بوب-أب أصلي على أندرويد** — مع مثال كامل وشغال على سماعة **oraimo FreePods 3C**.

![Oraimo 3C Popup Preview](assets/preview.png)

## 💡 Why This Project Exists
Many budget and mid-range Bluetooth earbuds don't include Google Fast Pair or native system popups on Samsung/Android phones, and third-party popup apps usually drain battery by running constantly in the background.

This repository shows a clean, lightweight, **0% background-service** way to build your own custom popup app for **any** Bluetooth earbuds:
- Uses Android's native `CompanionDeviceService` + `ACL_CONNECTED` / `ACL_DISCONNECTED` triggers so the OS wakes the app **only** for a few seconds when your earbuds connect or disconnect.
- Reads live battery levels directly via Android's Bluetooth API — plus includes a live-verified **Jieli RCSP (`JL_SPP`)** reader (`JieliSppBatteryReader.java`) for separate **`L` / `R` / `Case`** percentages on Jieli-based TWS earbuds.
- Plays custom 3D open/close Animated WebP visuals, highlights single-earbud mode, defers playback until screen unlock (`ACTION_USER_PRESENT`), and requires **zero** `INTERNET` permission and **zero** third-party libraries.

## 🛠️ Adapt It for ANY Earbuds in 3 Steps
1. **Set your earbuds' MAC & display name** in [`app/src/main/java/com/oraimopopup/MainActivity.java`](app/src/main/java/com/oraimopopup/MainActivity.java):
   ```java
   public static final String TARGET_MAC = "08:E4:DF:A2:97:AB";
   public static final String TARGET_NAME = "Oraimo 3C";
   ```
2. *(Optional)* Replace the animations/images in `app/src/main/res/drawable-nodpi/` with your own earbuds' photos or WebP animations.
3. **Build the signed APK on Windows** (no Android Studio or Gradle required):
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\setup-toolchain.ps1
   powershell -ExecutionPolicy Bypass -File .\build-apk.ps1
   ```
   This outputs a ready-to-install, v3-signed `Oraimo3CPopup.apk`.

## 📂 Project Structure
- `app/src/main/java/com/oraimopopup/JieliSppBatteryReader.java` — Jieli RCSP `E1` auth + live `0xC2` (`L` / `R` / `Case`) battery parser (works on Jieli TWS chips; non-Jieli earbuds automatically fall back to standard Android HFP battery)
- `app/src/main/java/com/oraimopopup/PopupActivity.java` — Translucent bottom-sheet 3D animated popup
- `app/src/main/java/com/oraimopopup/OraimoCompanionService.java` — Zero-background OS `CompanionDeviceService`
- `app/src/main/java/com/oraimopopup/BluetoothInstantReceiver.java` — Sub-second `ACL_CONNECTED` / `ACL_DISCONNECTED` receiver
- `app/src/main/java/com/oraimopopup/PopupTrigger.java` — Deduplication + locked-screen unlock deferral (`ACTION_USER_PRESENT`)
- `app/src/main/java/com/oraimopopup/MainActivity.java` — Minimal 2-step permissions & color switcher UI

## 📄 License
MIT License — feel free to fork, modify, and adapt for any Bluetooth earbuds!
