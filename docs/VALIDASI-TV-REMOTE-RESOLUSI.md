# Validasi Android TV: remote dan resolusi

Dokumen ini memisahkan pengujian otomatis dari pengujian perangkat nyata. CI dapat memeriksa kompilasi, lint, unit test, dan batas skala; CI tidak dapat membuktikan perilaku remote fisik atau hasil render HDMI.

## Cakupan otomatis
- Unit test skala untuk profil layar 854×480, 1280×720, 1920×1080, dan 3840×2160 (nilai profil dalam dp).
- Unit test sanitasi pilihan widget desktop (ID tidak dikenal dibuang dan duplikat dihapus).
- Build Debug dan Release compile-check, Android Lint, Unit Test, serta Signed Release pada GitHub Actions.

## Matriks perangkat nyata — masih menunggu perangkat
| Resolusi output | Pemeriksaan visual |
|---|---|
| 1280×720 (720p) | Desktop, taskbar, Start, Quick Settings, Notification Center, widget |
| 1920×1080 (1080p) | Desktop, taskbar, Start, Quick Settings, Notification Center, widget |
| 3840×2160 (4K) | Desktop, taskbar, Start, Quick Settings, Notification Center, widget |

## Remote / D-pad
1. D-pad atas/bawah/kiri/kanan harus berpindah fokus tanpa kehilangan fokus ke area kosong.
2. OK/Enter membuka tile aplikasi, widget pintasan, tombol panel, dan item Start.
3. BACK menutup panel aktif; jika tidak ada panel, launcher tetap terbuka.
4. MENU membuka Start; SETTINGS membuka Quick Settings; NOTIFICATION membuka Notification Center bila remote mengirim keycode tersebut.
5. Uji tekan lama pada tile aplikasi untuk membuka tindakan aplikasi.
6. Pastikan indikator fokus terlihat dari jarak sofa dan tidak tertutup taskbar/panel.

## Status
- [x] Unit test profil skala dan katalog widget ditambahkan.
- [ ] Uji remote fisik pada Android TV / Google TV.
- [ ] Screenshot dan inspeksi visual pada 720p, 1080p, dan 4K.
- [ ] Uji vendor TV box dan variasi density / overscan.

Jangan menyatakan identik 100% dengan Windows 11 sebelum semua pemeriksaan perangkat nyata di atas selesai.
