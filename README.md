# SIM SKALISKA (Android)

Aplikasi Android untuk **SIM SMK Yapalis Krian**, dibuat dengan [Capacitor](https://capacitorjs.com).
Aplikasi membuka SIM (`https://simtest.smkyapalis-krian.sch.id`) layar penuh, jadi isinya selalu mengikuti SIM.

**Unduh APK:** halaman [Releases](../../releases/latest) atau https://simtest.smkyapalis-krian.sch.id/unduh-apk

## Fitur
- Kamera & GPS untuk absen QR, foto selfie PKL/absen, dan cek jarak (diminta saat dibutuhkan).
- Unduhan PDF/Excel masuk folder Download.
- **Mode ujian CBT** (halaman `/cbt/`): Jangan Ganggu total (izin wajib), sematkan layar, blokir screenshot,
  layar tetap menyala, tombol Kembali nonaktif. Semua dikembalikan setelah keluar dari CBT.
- **Update otomatis**: cek versi saat aplikasi dibuka & setelah login (`/unduh-apk/versi.json`),
  plus tombol *Cek Update Aplikasi* di menu profil SIM.
- Halaman offline dengan tombol *Coba lagi* bila tidak ada internet.
- User agent diberi penanda `SIMSKALISKA-Android SIMSKALISKA-Ujian` (CBT mengenalinya sebagai exam browser).

## Build
GitHub Actions (`.github/workflows/apk.yml`) membangun APK bertanda tangan setiap push ke `main`
atau lewat *Actions › Build APK SIM SKALISKA › Run workflow*, lalu menerbitkannya sebagai Release `v1.0.<kode>`.
Kunci tanda tangan disimpan sebagai GitHub Secrets (`SIM_KEYSTORE_BASE64`, `SIM_KEYSTORE_PASSWORD`,
`SIM_KEY_ALIAS`, `SIM_KEY_PASSWORD`) dan tidak pernah masuk repo.

Ikon/splash dibuat dari `assets/` dengan `npm run ikon` (lalu `npx cap sync android`).
