# Arah UI iOWindows TV

## Target visual
Mengikuti komposisi desktop Windows 11: wallpaper sebagai kanvas utama, pintasan desktop di sisi kiri, taskbar bawah dengan kelompok ikon di tengah dan system tray di kanan, serta panel Start terpusat di atas taskbar. Panel memakai permukaan gelap/translusen, radius kecil, aksen biru, dan tipografi ringkas.

## Desktop
- Tidak menampilkan judul sambutan atau header aplikasi.
- Pintasan aplikasi favorit tersusun dalam dua kolom di sisi kiri.
- Ikon dan label berukuran ringkas, dengan fokus D-pad yang jelas.
- Wallpaper bawaan atau gambar pengguna mengisi seluruh latar.

## Taskbar
- Strip bawah selebar layar dengan tinggi ringkas.
- Start, Search, Task View, Settings, dan aplikasi terbaru berada di kelompok tengah.
- Network, volume, baterai, kalender/notifikasi, dan jam berada di sisi kanan.
- Ikon aplikasi aktif memakai indikator garis bawah.

## Start Menu
- Panel berada di tengah, tepat di atas taskbar.
- Pencarian berada di bagian paling atas.
- Aplikasi disematkan disajikan dalam grid; rekomendasi aplikasi terbaru berada di bawahnya.
- Identitas launcher dan menu daya berada pada footer.
- Pencarian menyaring aplikasi tanpa mengubah susunan panel.

## Panel sistem
- Quick Settings muncul dari kanan bawah dan berisi pintasan pengaturan Android.
- Notification Center menggabungkan kalender dan notifikasi di sisi kanan.
- Panel mengikuti ukuran layar dan tidak menutupi taskbar secara tidak proporsional.

## Batasan dan validasi
- Android tidak menyediakan API publik untuk meniru blur acrylic Windows secara identik; transparansi warna digunakan sebagai fallback ringan.
- Status jaringan, suara, baterai, dan toggle perangkat tetap mengikuti kemampuan API Android.
- Tata letak perlu divalidasi pada TV 720p, 1080p, dan 4K serta diuji dengan remote D-pad.
- Sasaran visual adalah kemiripan komposisi Windows 11 tanpa mengorbankan kompatibilitas Android 6+ dan ukuran APK.
