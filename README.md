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

Gunakan keystore yang sama untuk setiap versi agar APK baru dapat memperbarui instalasi sebelumnya. Jangan membuat atau mengganti keystore untuk setiap build. Push ke `main` wajib memiliki keempat secret tersebut: job signed release akan menggagalkan CI jika signing tidak tersedia, sehingga hanya CI sukses dengan APK bertanda tangan yang diterbitkan. Pull request tetap menjalankan Unit Test, Build, dan Lint, tetapi tidak membuat Release.

Workflow publikasi melakukan checkout sebelum mengunduh APK agar artifact tidak terhapus oleh proses checkout. Artifact CI disimpan selama 7 hari (APK release bertanda tangan 14 hari). Workflow Artifact Cleanup berjalan otomatis setiap hari pukul 00.00 WIB dan mempertahankan 3 artifact terbaru untuk setiap nama/jenis artifact. Tidak ada workflow penghapusan riwayat run.

## Catatan kompatibilitas

Minimum SDK 23 (Android 6.0). Launcher memakai intent category HOME, LEANBACK_LAUNCHER, dan LAUNCHER agar dapat dipilih sebagai launcher TV sekaligus dikenali oleh app drawer Android biasa. Ketersediaan aplikasi TV bergantung pada launcher intent yang diekspos masing-masing aplikasi/perangkat. Untuk menjelajah seluruh penyimpanan bersama pada Android 11+, pengguna perlu mengizinkan akses khusus Kelola semua file di Pengaturan Android. Tanpa izin tersebut, Android membatasi daftar folder dan operasi tulis; aplikasi tidak meminta pemilihan root folder secara manual.

## Fitur yang sudah tersedia

- Home launcher dengan taskbar, Start Menu, pencarian, grid aplikasi, fokus awal untuk remote TV, dan daftar aplikasi terbaru dengan urutan yang dipertahankan.
- Deteksi aplikasi melalui kategori Android TV Leanback dan launcher Android biasa.
- Peluncuran aplikasi TV-only melalui komponen Leanback.
- Ikon aplikasi desktop, Start Menu, dan taskbar mencoba membuka aktivitas Android sebenarnya dalam mode freeform di atas desktop jika perangkat mendukungnya dan aktivitas aplikasi dapat diubah ukurannya.
- Jika Android 7.0+ atau fitur freeform perangkat tidak tersedia, tampilkan dialog penjelasan dengan pilihan **Buka full utuh** atau **Kembali**. Jika Android menolak permintaan jendela, dialog yang sama ditampilkan. Tidak membuat jendela aplikasi tiruan. Keputusan akhir apakah aktivitas pihak ketiga dapat di-resize tetap berada pada Android; sebagian firmware dapat mengabaikan batas jendela tanpa memberi notifikasi kepada launcher.
- Favorit yang dapat disematkan, dilepas, dan diurutkan; urutan tersimpan setelah aplikasi ditutup.
- Wallpaper Windows 11 Bloom sebagai bawaan, dengan pemilih wallpaper gambar kustom.
- Quick Settings berupa pintasan ke halaman Wi-Fi, Bluetooth, tampilan, suara, dan pengaturan Android.
- Notification Center dengan kalender, riwayat hingga 20 notifikasi, pembaruan saat panel terbuka, dan penghapusan riwayat lokal tanpa menutup notifikasi sistem.
- Widget desktop Jam, Kalender, Informasi perangkat, dan Pintasan pengaturan; posisi, ukuran, dan template jam dapat diatur dengan sentuhan atau remote.
- Pengaturan launcher untuk memilih launcher default dan mengelola akses notifikasi.
- This PC membuka Penyimpanan Internal (/storage/emulated/0) langsung tanpa pemilih folder; folder standar Android dan isi yang dapat diakses ditampilkan dengan navigasi remote.
- File Explorer memakai akses file sistem Android: Android 11+ dapat meminta izin khusus Kelola semua file untuk akses penuh; jika tidak diberikan, Explorer tetap dalam mode read-only sejauh yang diizinkan Android.
- Recycle Bin menyimpan item pada folder tersembunyi .iowindows_recycle_bin di penyimpanan internal, dengan pemulihan nama aman saat nama asal sudah digunakan.
- Ikon desktop This PC dan Recycle Bin memakai aset ICO Windows 11 dari paket ikon sistem yang diatribusikan pada dokumen aset. Recycle Bin berubah otomatis antara ikon kosong dan penuh.
- Daftar aplikasi mempertahankan beberapa aktivitas launcher dalam satu paket; tekan lama untuk memilih aktivitas lain jika tersedia.
- Ukuran teks mengikuti skala responsif UI pada berbagai resolusi.
- Status Wi-Fi, Bluetooth, dan baterai diperbarui ketika perubahan sistem diterima.

## Pekerjaan dan validasi yang masih diperlukan

- Uji navigasi D-pad dan fokus remote pada perangkat Android TV fisik.
- Uji layout pada resolusi 720p, 1080p, dan 4K serta berbagai kepadatan layar.
- Verifikasi perilaku Notification Listener dan intent pengaturan pada beberapa vendor Android TV.
- Evaluasi performa startup, konsumsi memori, dan ukuran APK pada perangkat kelas rendah.

Fitur yang membuka halaman sistem Android merupakan pintasan; launcher tidak mengubah toggle perangkat secara langsung. Menu daya hanya memindahkan launcher ke latar belakang dan tidak mematikan atau me-reboot perangkat.


## Ikon Windows 11

Taskbar memakai aset ICO Windows 11 lokal untuk Start, Search, Task View, Settings, Network, dan Calendar. Aset disimpan di `app/src/main/assets/windows11/`, dimuat dari penyimpanan aplikasi, dan sumbernya dicatat di [dokumen atribusi ikon](docs/ASET-IKON-WINDOWS11.md). Ikon dibaca secara lokal dan tidak memerlukan akses jaringan saat aplikasi berjalan.
