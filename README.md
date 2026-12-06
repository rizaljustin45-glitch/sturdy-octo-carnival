# Auto App Switcher

Kotlin, minSdk 24, tanpa root, tanpa library AndroidX (hanya kotlinx-coroutines).

## Membuat APK
**Android Studio:** File > Open folder ini > tunggu sync > Build > Build APK(s).
APK: `app/build/outputs/apk/debug/app-debug.apk`

**Tanpa Android Studio:** upload folder ini ke repo GitHub, buka tab Actions > "Build APK" > Run workflow,
lalu unduh artifact `AutoAppSwitcher-debug-apk`.

## Memakai
1. Pasang APK, buka aplikasi, izinkan notifikasi.
2. Pilih 1-10 aplikasi, atur urutan, isi durasi Putaran 1 dan 2 (detik).
3. Tekan START > aktifkan "Auto App Switcher" di Pengaturan > Aksesibilitas, kembali, tekan START lagi.
4. Kontrol juga tersedia dari notifikasi (PAUSE/RESUME, STOP).

5. Kontrol mengambang (Pause/Resume, Next, Stop) muncul di atas aplikasi lain saat proses berjalan; geser dengan menyeret teks namanya. Bisa dimatikan lewat centang di layar utama.
