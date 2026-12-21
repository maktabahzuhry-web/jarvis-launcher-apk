# JARVIS / Nusantara (Paijah) / Al-Andalus (Majnun) — Android Tablet Home Launcher APK

Paket ini sudah dibungkus sebagai proyek **Android Home Launcher asli** (bukan sekadar shortcut web) siap di-compile di **GitHub Actions**.

## Fitur Native Android di Dalam APK
- **Terdaftar sebagai Home Launcher Android:** Mengandung `android.intent.category.HOME` + `DEFAULT` + `singleTask` + `stateNotNeeded="true"` sehingga bisa dijadikan **Layar Utama (Home Screen) default** di tablet Android.
- **Bridge `TALK TO JARVIS / PAIJAH / MAJNUN` ke Gemini Live:**
  - Di dalam APK, menekan tombol suara bawah otomatis memanggil aplikasi **Google Gemini** (`com.google.android.apps.bard`) secara *native* tanpa error WebView.
  - Jika aplikasi Gemini belum ada, otomatis memanggil **Voice Assistant default** (`ACTION_VOICE_COMMAND`), lalu cadangan terakhir ke `gemini.google.com/app`.
- **Izin Mikrofon Otomatis:** `MainActivity.java` meminta izin `RECORD_AUDIO` dan mengizinkan `WebChromeClient.onPermissionRequest()` agar akses suara bebas error.
- **Ringan Tanpa Gambar Berat:** Tema Jawa & Arab memakai warna polosan bermotif CSS murni (~54 KB total zip).

## Langkah Build di GitHub Actions
1. Buat repository baru di GitHub (contoh: `jarvis-launcher-apk`).
2. Ekstrak **`jarvis-launcher-github-apk.zip`**, lalu upload **seluruh isinya** (`www/`, `native/`, `package.json`, `capacitor.config.json`, `README.md`, dan **`.github/workflows/build-apk.yml`**).
3. Buka tab **Actions** → pilih **Build Android Tablet Launcher APK** (atau klik **Run workflow**).
4. Setelah centang hijau **✓**, unduh **`JARVIS-Launcher-APK`** di bagian **Artifacts**, ekstrak, lalu install **`app-debug.apk`** di tablet.

## Cara Menjadikan Layar Utama (Default Launcher) di Tablet
Setelah APK terpasang:
1. Tekan tombol **Home** di tablet Android Anda.
2. Pilih **JARVIS Launcher** → tekan **Selalu (Always)**.
3. Pastikan aplikasi **Google Gemini** juga terpasang di tablet agar tombol **TALK TO JARVIS / PAIJAH / MAJNUN** langsung membuka Gemini Live.
