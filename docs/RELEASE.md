# Merilis VEXMOTION

## 1. Buat keystore (sekali saja)
    ./scripts/make-keystore.sh
Lalu salin `keystore.properties.example` menjadi `keystore.properties` dan isi kata sandinya.
**Cadangkan berkas `.jks` dan kata sandinya di dua tempat aman.** Tanpanya, pembaruan aplikasi tidak bisa dirilis.
`keystore.properties` dan `*.jks` sudah diabaikan git.

## 2. Bangun
    ./gradlew testDebugUnitTest      # semua tes unit harus lulus
    ./gradlew assembleRelease        # APK: app/build/outputs/apk/release/app-release.apk
    ./gradlew bundleRelease          # AAB untuk Google Play: app/build/outputs/bundle/release/
Tanpa keystore, `assembleRelease` tetap jalan tetapi menghasilkan `app-release-unsigned.apk` yang tidak bisa dipasang.
Versi diatur di `gradle.properties` (`vex.versionCode`, `vex.versionName`) atau lewat `-Pvex.versionCode=11 -Pvex.versionName=0.10.0`.
Simpan `app/build/outputs/mapping/release/mapping.txt` tiap rilis agar jejak crash bisa dibaca.

## 3. Periksa dan pasang
    apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
    adb install -r app/build/outputs/apk/release/app-release.apk
Build debug memakai ID `com.vexmotion.app.debug`, jadi bisa terpasang berdampingan dengan versi rilis.

## 4. Tanpa Android Studio: GitHub Actions
- Setiap push menjalankan lint, tes, dan membangun APK debug yang bisa diunduh dari tab Actions (artefak `vexmotion-debug-apk`).
- Rilis bertanda tangan: tambahkan secret `VEX_KEYSTORE_BASE64` (hasil `base64 -w0 vexmotion-release.jks`), `VEX_KEYSTORE_PASSWORD`,
  `VEX_KEY_ALIAS`, `VEX_KEY_PASSWORD`, lalu dorong tag: `git tag v0.10.0-beta && git push origin v0.10.0-beta`.

## 5. Daftar uji manual sebelum membagikan APK
Belum ada pengujian di perangkat nyata untuk bagian-bagian di bawah ini. Uji di minimal dua HP (satu lama, satu baru):
- Buat, ganti nama, duplikat, ekspor, impor, hapus proyek; proyek bertahan setelah aplikasi ditutup.
- Impor video (vertikal dan horizontal, 30 dan 60 fps) dan gambar (termasuk foto dengan rotasi EXIF).
- Putar, geser, Frame +/-; video tidak miring, tidak hitam, tidak tersendat.
- Timeline: pindah, trim, pisah, duplikat, urutan, snapping, urungkan/ulangi; tiga video bertumpuk.
- Keyframe: posisi/skala/rotasi/opasitas beranimasi saat diputar; keyframe ikut bergeser saat layer dipindah.
- Bentuk vektor: tambah persegi/elips/poligon/bintang; ubah warna isi dan garis tepi; geser, skala, putar, dan beri keyframe seperti layer lain.
- Pen tool: gambar path dengan ketukan dan seretan, tutup lewat titik pertama; sunting titik dan pegangan; sisipkan dan hapus titik; urungkan per gestur. Titik harus jatuh tepat di bawah jari, juga setelah layer diputar/diskalakan.
- Proyek berisi bentuk: tutup, buka lagi, ekspor .vex lalu impor; bentuk tetap ada.
- Putar layar, minimalkan aplikasi lalu kembali (preview pulih, bentuk tetap tergambar).
- Build rilis (bukan debug) berjalan sama; R8 tidak memutus penyimpanan/pembacaan proyek.

## 6. Google Play
- targetSdk 35, tanpa kode native (64-bit aman), tanpa izin sensitif, tanpa INTERNET, `allowBackup=false`.
- Unggah AAB, bukan APK. Isi formulir Data Safety: aplikasi tidak mengumpulkan atau mengirim data apa pun.
- Siapkan kebijakan privasi, ikon 512 px, dan tangkapan layar. Ikon adaptif ada di `app/src/main/res`.
