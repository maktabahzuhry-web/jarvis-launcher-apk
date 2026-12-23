# JARVIS × Pusat Kreator Tablet Launcher v4.0

Seluruh file siap diunggah langsung ke repository GitHub untuk build APK otomatis via GitHub Actions.

## Isi File
- `package.json` — Konfigurasi Capacitor 6 (`v4.0.0`)
- `capacitor.config.json` — Offline-safe (`www/index.html`, bebas error `404`)
- `patch_manifest.py` — Patch izin Launcher, Kamera/Senter, Mikrofon, Downloads, `androidx.browser`, dan keystore permanen
- `native/MainActivity.java` — Jembatan `window.AndroidLauncher` (JARVIS + Pusat Kreator)
- `native/FloatingBrowserOverlay.java` — Browser mengambang native **4×7** (28 tab, drag GPU `⠿`, `2×2`, Desktop/HP, menu tekan lama Chrome, unduhan penuh)
- `native/PkDownloadEngine.java` — Mesin unduhan native 8 kategori folder + `MediaStore.Downloads`
- `.github/workflows/build-apk.yml` — Workflow GitHub Actions (Google Maven mirror anti-`429` + keystore permanen)
- `www/index.html` — Antarmuka JARVIS / Nusantara (Paijah) / Al-Andalus (Majnun) terintegrasi
