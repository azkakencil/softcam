# Cara membuat APK SoftCam

## Opsi A: Android Studio (paling mudah)
1. Ekstrak zip, buka Android Studio -> Open -> pilih folder proyek.
2. Tunggu Gradle sync selesai (butuh internet, unduhan pertama sekitar 1-2 GB).
3. Menu: Build -> Build Bundle(s) / APK(s) -> Build APK(s).
4. File hasil: app/build/outputs/apk/debug/app-debug.apk

## Opsi B: Terminal
Prasyarat: JDK 17+ dan Android SDK (platform 36, build-tools), set ANDROID_HOME.

    ./gradlew assembleDebug

Hasil: app/build/outputs/apk/debug/app-debug.apk

## Instal ke HP
    adb install -r app/build/outputs/apk/debug/app-debug.apk
atau salin APK ke HP dan aktifkan "Install dari sumber tidak dikenal".

## Catatan
- debug.keystore sudah disertakan (password: android) untuk menandatangani APK debug.
- Untuk APK release, siapkan my-upload-key.jks lalu set env KEYSTORE_PATH, STORE_PASSWORD, KEY_PASSWORD, kemudian ./gradlew assembleRelease
- Uji di HP asli: multi-lensa (0.6x) dan EIS tidak jalan di emulator.

## Opsi C: GitHub Actions (tanpa install apa pun di PC)
1. Buat repo GitHub baru, unggah seluruh isi proyek (folder .github harus ikut).
2. Buka tab **Actions** -> workflow **Build SoftCam APK** -> **Run workflow**.
3. Setelah hijau, buka run tersebut, unduh **SoftCam-APK** di bagian Artifacts.
   (Build otomatis juga jalan setiap push ke main/master.)

### APK release (opsional)
Isi di Settings -> Secrets and variables -> Actions:
- KEYSTORE_BASE64  (hasil: base64 -w0 my-upload-key.jks)
- STORE_PASSWORD
- KEY_PASSWORD
Alias key harus "upload". Lalu jalankan workflow dengan build_type = release,
atau push tag, misalnya: git tag v1.0 && git push --tags (otomatis membuat GitHub Release berisi APK).

### GEMINI_API_KEY (opsional)
Tambahkan sebagai secret GEMINI_API_KEY bila aplikasi memakainya.
