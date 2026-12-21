# Changelog

## 0.12.0-beta
- 15 efek baru, jadi total 19, dikelompokkan dalam 5 kategori di panel Efek (pilih kategori dulu, lalu efeknya):
  - Blur: Gaussian Blur (radius mendatar dan tegak terpisah, sampai 100 px), Blur gerak (sudut dan panjang), Blur zoom (jumlah dan titik pusat); Blur cepat dari Tahap 11 tetap ada.
  - Warna: Level (titik hitam, titik putih, gamma), Tint dan hitam-putih (peta kecerahan ke dua warna).
  - Cahaya: Glow (ambang terang, radius, intensitas, warna), Bayangan (geser, blur, opasitas, warna), Vinyet.
  - Keying: Chroma Key (warna kunci, kemiripan, kehalusan tepi, pengurangan spill; dihitung di ruang warna CbCr sehingga bayangan pada layar hijau ikut terhapus) dan Luma Key (hapus bagian gelap atau terang).
  - Stilisasi: Pertajam, Mosaik, Grain film (berganti 24 kali per detik), Aberasi kromatik, Gelombang (bergerak menurut waktu).
- Semua parameter bisa dianimasikan dengan keyframe seperti di Tahap 11. Parameter pilihan (mis. "Hapus bagian: Gelap/Terang") tampil sebagai nama pilihan dengan slider berposisi diskret.
- Engine: efek yang butuh gambar aslinya (Glow, Bayangan) memakai buffer ketiga supaya masukannya tidak tertimpa lintasan sendiri; buffer ketiga hanya dibuat bila ada efek seperti itu, jadi layer tanpa efek jenis ini tidak memakai memori tambahan.
- Format proyek tetap v8: proyek dari 0.11 terbaca tanpa perubahan. Proyek yang memakai efek baru dibuka di 0.11 tanpa efek tersebut (dilewati, data tidak hilang).
- Pengujian: 42 tes unit efek (katalog, evaluasi keyframe, penjadwal buffer) dan semua shader divalidasi sebagai GLSL ES 1.00 (`scripts/validate-shaders.sh`, dijalankan CI). Perilaku tiap efek juga diperiksa dengan menjalankan shadernya pada GL perangkat lunak (Mesa llvmpipe) pada gambar uji. **Belum diuji di HP**: kecepatan dan tampilan di GPU Mali/Adreno/PowerVR yang sebenarnya perlu kamu konfirmasi.
- Batasan: Gaussian Blur (juga dipakai Glow dan Bayangan) dikerjakan 2 tahap x 17 titik per sumbu; pada tepi yang sangat tajam ia menyimpang sekitar 1% dari Gaussian ideal (terukur ≤0,9% pada radius 12-100 px), jauh di bawah batas terlihat pada gambar nyata. Efek ditumpuk di tekstur kerja seukuran preview (maks 2048 px), jadi Blur, Glow, dan Bayangan pada layer yang diperbesar jauh tampak lembut; ekspor (Tahap 14) merender pada resolusi keluaran. Chroma Key belum punya pipet warna: warna kunci dipilih dari warna cepat atau slider rona/saturasi/kecerahan. Gaussian Blur memakai 4 lintasan, Glow dan Bayangan 5 lintasan plus satu buffer tambahan, jadi jauh lebih berat daripada efek warna; beberapa efek berat pada layer 4K bisa menurunkan kelancaran preview. Menumpuk banyak padding (Glow + Bayangan + blur) dibatasi 400 px total.

## 0.11.0-beta
- Engine efek: tiap layer (video, gambar, bentuk, teks) punya daftar efek, sampai 8, diterapkan berurutan dari atas ke bawah. Urutan render: sumber, mask, efek, lalu transform dan opasitas.
- Parameter efek bisa dianimasikan dengan keyframe di playhead (tombol berlian, sebelumnya/berikutnya, jenis interpolasi), sama seperti properti transform. Warna efek statis.
- Panel Efek: tambah, urutan naik/turun, aktif/mati, reset, hapus. Memindahkan layer di timeline ikut menggeser keyframe efeknya.
- Efek bawaan untuk menguji engine: Kecerahan dan kontras, Rona dan saturasi, Negatif, dan Blur cepat (dua lintasan dengan ruang tambahan di sekeliling layer). Efek unggulan (Gaussian Blur, Glow, Chroma Key, dan lainnya) menyusul di Tahap 12.
- Efek yang melebar keluar tepi layer (blur) tidak terpotong: layer dirender ke tekstur kerja dengan ruang tambahan sesuai kebutuhan efek.
- Format proyek v8. Proyek v1-v7 tetap terbaca; v8 tidak bisa dibuka aplikasi versi lama. Efek bertipe tidak dikenal (dari versi baru) disimpan apa adanya dan dilewati saat render.
- Efek yang gagal dikompilasi di perangkat tertentu dilewati dengan pesan; layer tetap tampil tanpa efek itu.
- Batasan: tekstur kerja efek mengikuti ukuran preview (maks 2048 px), jadi layer yang diperbesar jauh dengan efek tampak lembut di preview; ekspor (Tahap 14) merender pada resolusi keluaran. Blur cepat kasar pada radius besar.

## 0.10.0-beta
- Mask untuk semua jenis layer (video, gambar, bentuk, teks): persegi, elips, atau path gambar tangan dengan pen tool. Sampai 8 mask per layer, diproses berurutan dari atas ke bawah.
- Mode: Tambah, Kurangi, Irisan. Opsi per mask: balik area, feather (tepi lembut), opasitas, perluasan (positif/negatif), aktif/mati, urutan, duplikat, hapus.
- Mask mengikuti posisi, skala, rotasi, dan anchor layer, sehingga ikut bergerak saat layer dianimasikan. Garis tepi mask tampil putus-putus di preview (yang terpilih lebih tebal).
- Mask pertama yang bukan Tambah membuat layer terlihat penuh lebih dulu: satu mask Kurangi = "layer kecuali area ini". Mask dengan kurang dari 3 titik (sedang digambar) belum berlaku.
- Format proyek v7 (mask). Proyek v1-v6 tetap terbaca; proyek v7 tidak bisa dibuka aplikasi versi lama.
- Belum ada: keyframe pada mask (path morph, feather, opasitas), mask dari layer lain (track matte), mask per-bentuk-teks. Nilai mask statis sepanjang layer.
- Mask dirasterisasi hingga 2x piksel kanvas (maks 1536 px); ekspor (Tahap 14) akan merasterisasi ulang pada resolusi keluaran. Menyeret titik mask merasterisasi ulang terus-menerus; pada layer 4K dan beberapa mask preview bisa terasa berat.

## 0.9.0-beta
- Layer teks: ketik beberapa baris, pilih font sistem (Sans, Sans medium, Sans sempit, Sans hitam, Serif, Monospace, Cursive, Kasual), tebal, miring, rata kiri/tengah/kanan, ukuran, spasi baris dan huruf, warna isi, dan garis tepi. Posisi/skala/rotasi/opasitas/anchor dan keyframe berlaku seperti layer lain.
- Bungkus teks: lebar kotak opsional; teks dibungkus per kata di dalam kotak.
- Pemilih warna bebas (rona, saturasi, kecerahan) di panel teks dan panel bentuk, selain 10 warna cepat.
- Mengetik digabung menjadi satu langkah urungkan (setelah jeda 0,7 detik atau saat kolom kehilangan fokus). Papan ketik tidak lagi menutupi kolom teks.
- Format proyek v6 (layer teks). Proyek v1-v5 tetap terbaca; proyek v6 tidak bisa dibuka aplikasi versi lama.
- Belum ada: font kustom (impor .ttf/.otf), keyframe warna/ukuran/isi teks, animasi per huruf atau per kata, gaya campuran dalam satu layer, teks pada path, bayangan dan latar teks (lewat engine efek, Tahap 11-12). Emoji berwarna tidak ikut warna isi. Perataan kiri/kanan mengikuti arah tulisan.
- Teks dirasterisasi hingga 2x piksel kanvas (maks 2048 px); diperbesar jauh lewat keyframe skala akan tampak lembut di preview (ekspor Tahap 14 akan merasterisasi ulang sesuai skala).

## 0.8.0-beta
- Layer bentuk vektor: persegi, elips, poligon, bintang, dan path bebas. Warna isi, garis tepi (lebar, warna, sambungan sudut), serta posisi/skala/rotasi/opasitas/anchor dan keyframe seperti layer lain.
- Pen tool di atas preview: ketuk = titik sudut, seret = kurva halus dengan pegangan, ketuk titik pertama = tutup path. Mode sunting: seret titik dan pegangan, sisipkan titik di garis, hapus titik, ganti halus/sudut.
- Format proyek v5 (layer bentuk). Proyek v1-v4 tetap terbaca; proyek v5 tidak bisa dibuka aplikasi versi lama.
- Belum ada: warna yang bisa dianimasikan dan morphing path (keyframe pada bentuk), pemilih warna bebas (saat ini 10 warna), pusat anchor otomatis untuk path gambar tangan, boolean antar-bentuk.
- Bentuk dirasterisasi hingga 2x piksel kanvas; diperbesar jauh lewat keyframe skala akan tampak lembut di preview (ekspor Tahap 14 akan merasterisasi ulang sesuai skala).

## 0.7.0-beta
- Grafik animasi: nilai properti terhadap waktu, titik keyframe bisa diseret (waktu dan nilai).
- Editor kurva Bezier kustom dengan 8 preset (termasuk Overshoot dan Antisipasi) dan papan dua titik kontrol.
- Motion path di preview: jejak posisi dengan titik keyframe yang bisa diseret.

## 0.6.0-beta
Rilis beta pertama. **Belum bisa mengekspor video** (lihat "Belum ada").

Ada:
- Dashboard proyek: buat (720p/1080p/1440p/4K, 24/30/60 fps), ganti nama, duplikat, hapus, impor/ekspor `.vex` (zip dengan media).
- Impor video dan gambar; preview GPU dengan putar, geser, dan lompat per frame.
- Timeline multi-layer: pindah, trim, pisah, duplikat, urutan, snapping magnetik, zoom, urungkan/ulangi, autosave.
- Keyframe: posisi, skala, rotasi, opasitas, anchor; interpolasi Hold/Linear/Ease In/Ease Out/Ease In-Out; geser langsung di preview.

Belum ada (direncanakan, belum dikerjakan):
- Ekspor video MP4 (H.264/H.265), audio, efek visual, layer teks dan bentuk vektor, masking,
  pegangan tangen spasial untuk motion path, proxy preview, optimasi proyek besar.
- Pengujian di berbagai perangkat.
