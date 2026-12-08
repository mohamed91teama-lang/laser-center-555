# Laser Guide — Android (OTG UVC Camera)

Converted from the Python Tkinter/OpenCV desktop app (`main.py` & `serial_system.py`) to native Android (Kotlin + OpenCV + USB OTG UVC).

## Key Changes
- **USB OTG Camera (`com.herohan:UVCAndroid:1.0.13`)**: Automatically detects USB UVC cameras connected via OTG, requests USB permission, and streams NV21 frames directly into OpenCV without root.
- **Default Language = English (`en`)**: Both the Activation screen and Main screen default to English, with a live toggle to switch to Arabic (`العربية`).
- **Offline Serial System (`SerialSystem.kt`)**: Uses the exact same `SECRET_KEY` and HMAC-SHA256 algorithm as `serial_system.py`. The Android device ID (`Settings.Secure.ANDROID_ID`, SHA-256 32-char hex) is used as the HWID, so your existing Python keygen works unchanged.

## How to Build APK
1. Extract `LaserGuide_Android.zip`.
2. Open the folder in **Android Studio** (Jellyfish or newer).
3. Wait for Gradle sync to download `org.opencv:opencv:4.10.0` and `com.herohan:UVCAndroid:1.0.13`.
4. Connect your Android phone and click **Run** (or **Build > Build Bundle(s) / APK(s) > Build APK(s)**).
