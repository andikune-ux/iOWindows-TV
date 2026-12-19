# iOWindows TV

Launcher Android TV bergaya Windows 11, dirancang untuk Android 6.0 (API 23) ke atas.

## Sasaran

- Antarmuka TV-first dengan taskbar terpusat, Start Menu, grid aplikasi, jam, dan panel status.
- Navigasi penuh menggunakan remote TV (D-pad, OK/Enter, Back).
- Implementasi native Kotlin tanpa WebView dan tanpa framework UI berat.
- Kompatibilitas perangkat Android TV dengan spesifikasi rendah.
- Tidak menjalankan service latar belakang yang tidak diperlukan.

## Build

Build memakai Gradle 8.9, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, dan JDK 17.

```bash
gradle assembleDebug
gradle testDebugUnitTest
gradle lintDebug
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions CI/CD

Workflow dipisah agar Unit Test, Build APK, dan Android Lint berjalan paralel. Release hanya diterbitkan setelah CI berhasil dan APK ditandatangani dengan keystore permanen.

Untuk mengaktifkan publikasi Release, tambahkan GitHub Actions Repository Secrets berikut:

- `IOWINDOWS_SIGNING_KEYSTORE_BASE64`: file keystore JKS/PKCS12 yang dikodekan Base64.
- `IOWINDOWS_SIGNING_STORE_PASSWORD`: password keystore.
- `IOWINDOWS_SIGNING_KEY_ALIAS`: alias key.
- `IOWINDOWS_SIGNING_KEY_PASSWORD`: password key.

Gunakan keystore yang sama untuk setiap versi agar APK baru dapat memperbarui instalasi sebelumnya. Jangan membuat atau mengganti keystore untuk setiap build. Jika secrets belum tersedia, Unit Test, Build, dan Lint tetap berjalan; publikasi Release bertanda tangan dilewati.

Workflow publikasi melakukan checkout sebelum mengunduh APK agar artifact tidak terhapus oleh proses checkout. Artifact CI disimpan selama 7 hari (APK release bertanda tangan 14 hari). Workflow Artifact Cleanup berjalan otomatis setiap hari pukul 00.00 WIB dan mempertahankan 3 artifact terbaru untuk setiap nama/jenis artifact. Tidak ada workflow penghapusan riwayat run.

## Catatan kompatibilitas

Minimum SDK 23 (Android 6.0). Launcher memakai intent category HOME dan LEANBACK_LAUNCHER. Ketersediaan aplikasi TV bergantung pada launcher intent yang diekspos masing-masing aplikasi/perangkat.

## Status

Fondasi awal proyek. UI dan alur navigasi akan disempurnakan bertahap berdasarkan pengujian di perangkat TV fisik.
