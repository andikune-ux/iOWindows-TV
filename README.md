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

## Catatan kompatibilitas

Minimum SDK 23 (Android 6.0). Launcher memakai intent category HOME dan LEANBACK_LAUNCHER. Ketersediaan aplikasi TV bergantung pada launcher intent yang diekspos masing-masing aplikasi/perangkat.

## Status

Fondasi awal proyek. UI dan alur navigasi akan disempurnakan bertahap berdasarkan pengujian di perangkat TV fisik.
