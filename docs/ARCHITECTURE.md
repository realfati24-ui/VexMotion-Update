# Arsitektur VEXMOTION

Aturan dependensi (modul bawah tidak boleh mengimpor modul di atasnya; dipaksa lewat deklarasi dependensi Gradle):

    app -> editor, project, export, media, ui-components
    editor -> timeline, project, renderer, effects, animation, media, audio, ui-components
    timeline -> animation, project, core
    renderer -> effects, animation, media, core
    export -> renderer, audio, media, core
    effects, animation, media, audio -> core
    vector, text -> (tidak bergantung modul lain)
    project -> core, animation (api), vector (api), text (api)
    timeline, renderer, editor -> juga bergantung pada text

Keputusan: minSdk 26, target 35, GLES 3.0, MediaCodec/MediaMuxer (tanpa FFmpeg di awal), MOV dan Vulkan ditunda.

## Penyimpanan proyek (Tahap 3)
- Sumber kebenaran: berkas `files/projects/{uuid}.vex` (JSON berversi: `format`, `formatVersion`, metadata proyek). Ditulis atomik (tmp, fsync, rename).
- Room (`vexmotion.db`) hanya indeks untuk dashboard; `syncIndex()` membangun ulang indeks dari disk saat startup dan membuang sisa `.tmp`.
- Impor selalu membuat proyek baru dengan ID baru. Format yang lebih baru dari aplikasi ditolak dengan pesan jelas.
- `AutosaveManager`: debounce 2 detik, `flush()` saat editor ditutup. Mulai dipakai editor di Tahap 4-5.
- Tahap 4 akan menambah referensi media; saat itu .vex menjadi kontainer zip (project.json + aset) dengan pembaca yang tetap menerima .vex JSON lama.

## Media dan preview (Tahap 4)
- Media yang diimpor disalin ke `files/projects/{id}.media/` (tetap ada walau berkas asli dipindah) dan dicatat di `ProjectDoc.media` (formatVersion 2; versi 1 tetap terbaca).
- `.vex` hasil ekspor kini zip: `project.json` + `media/{fileName}`. Impor menerima zip maupun .vex JSON lama, selalu dengan ID baru.
- Preview: `PreviewPlayer` (modul renderer) = GLSurfaceView (GLES 3 context, shader GLSL 1.00) + `VideoDecoder` (MediaCodec ke SurfaceTexture, tekstur OES) di thread khusus.
  Seek akurat per frame: seek ke keyframe sebelumnya, decode maju, buang frame sebelum target. `FrameGate` menyinkronkan decoder dan GL sehingga tiap frame tampil.
- Penyimpangan dari rencana Tahap 1: modul `editor` bergantung langsung pada `project`.

## Timeline multi-layer (Tahap 5)
- `ProjectDoc.layers: List<LayerDoc>` (formatVersion 3; v1/v2 tetap terbaca). Indeks 0 = paling belakang. Satu layer = satu potongan media
  (`inUs`, `durationUs`) di posisi `startUs`. Pisah menghasilkan dua layer (seperti Alight Motion).
- `timeline` module: `TimelineOps` (fungsi murni: add, move, trimStart/End, split, duplicate, delete, reorder), `Snapping`, `History` (undo/redo berbasis snapshot).
  Satu gestur drag = satu entri riwayat; preview baru diperbarui saat drag selesai.
- Editor adalah penulis tunggal dokumen saat terbuka. Semua penyimpanan lewat `AutosaveManager` (debounce 2 detik, serial, aman thread) dan flush saat layar dijeda/ditutup.
- `CompositionPlayer` (modul renderer): thread mesin memegang jam komposisi; satu `LayerRunner` (thread + MediaCodec) per layer video yang terlihat
  atau akan terlihat dalam 0,8 detik; renderer menggambar slot belakang ke depan. Maksimal 3 decoder aktif (layer video paling belakang dilewati).
- Belum ada audio (Tahap 13).

## Keyframe dan transform (Tahap 6)
- Modul `animation`: `AnimatedFloat` (nilai statis `base` atau daftar `Keyframe` terurut), interpolasi Hold/Linear/Ease In/Ease Out/Ease In-Out/Bezier.
  Semua kurva ease memakai satu solver cubic-bezier (Newton-Raphson, cadangan bisection); Ease In = (0.42,0,1,1), Ease Out = (0,0,0.58,1), Ease In-Out = (0.42,0,0.58,1).
  Interpolasi sebuah keyframe berlaku untuk segmen menuju keyframe berikutnya. Editor Bezier dan motion path: lihat bagian Tahap 7.
- `Transform` per layer (`LayerDoc.transform`, formatVersion 4; v1-v3 tetap terbaca): posisi X/Y, skala X/Y, rotasi, opasitas, anchor X/Y.
  Satuan: piksel kanvas, asal di tengah, Y ke bawah; rotasi searah jarum jam; skala 1 = 100%.
- Waktu keyframe = waktu timeline absolut. Memindahkan layer menggeser keyframe-nya; trim tidak menggeser; pisah/duplikat menyalin transform (animasi tetap kontinu).
- Mengubah properti yang sudah beranimasi di waktu tanpa keyframe otomatis membuat keyframe (auto-key); properti statis hanya berubah nilainya.
- Renderer: matriks tiap layer = NDC * posisi * rotasi * skala * (-anchor) * ukuran aspect-fit, opasitas dikalikan di fragment shader (premultiplied alpha), scissor ke kanvas.
  `CompositionPlayer.updateTransforms` memperbarui transform tanpa menghentikan pemutaran atau membuka ulang decoder, sehingga slider dan geser di preview langsung terlihat.
- Belum ada: keyframe warna (butuh layer shape/teks, Tahap 8-9) dan properti mask (Tahap 10).

## Editor grafik dan motion path (Tahap 7)
- Setiap keyframe menyimpan kurva segmennya sebagai cubic-bezier ternormalisasi (x1,y1,x2,y2): x dibatasi 0..1, y boleh di luar 0..1 (overshoot/antisipasi).
  Nama interpolasi bawaan (Linear, Ease In, Ease Out, Ease In-Out) memetakan ke titik kontrol tertentu lewat `Keyframe.controlPoints()`, sehingga papan Bezier
  bisa mulai dari kurva apa pun dan mengubahnya menjadi BEZIER kustom. Preset ada di `EasePresets`.
- `GraphScale` (animation) = pemetaan waktu/nilai ke piksel, murni dan teruji. Saat seret titik di grafik, skala dibekukan agar titik tidak berpindah akibat rentang yang menyesuaikan diri.
- Grafik nilai: ketuk = pindahkan playhead, seret titik = ubah waktu dan nilai (waktu dijaga di antara tetangganya, jarak minimal 1 frame, snap ke frame).
- Motion path: jejak (posisi X(t), posisi Y(t)) digambar di preview dengan titik keyframe yang bisa diseret. Kelengkungan berasal dari kurva ease X dan Y yang berbeda;
  pegangan tangen spasial (kurva bebas di antara dua posisi) belum ada.

## Grafik vektor dan pen tool (Tahap 8)
- Modul `vector` (murni, tanpa Android): `VectorPath` = daftar `PathNode` (titik + pegangan masuk/keluar relatif + flag `smooth`) + flag `closed`. Segmen i = kubik Bezier dari node i ke i+1 (melingkar bila tertutup).
  `PathOps` = operasi murni pen tool (tambah titik sudut/tarik, geser titik/pegangan, halus/sudut, hapus, sisipkan lewat de Casteljau tanpa mengubah bentuk, hit-test, kotak pembatas eksak). `ShapeFactory` membuat persegi (opsional bulat), elips, poligon, bintang sebagai path biasa, jadi semuanya bisa disunting dengan pen tool.
- `ShapeDoc` = path + isi + garis tepi. Warna ARGB statis (belum beranimasi). `LayerDoc.shape` terisi untuk layer bentuk (`mediaId` kosong, `inUs` = 0); durasi bebas seperti gambar. `ProjectDoc` formatVersion 5; `DocValidator` memeriksa (maks 2000 titik/path, lebar garis 0..2000, koordinat finit) dan layer bentuk tidak bergantung pada media.
- Koordinat path = ruang lokal layer (piksel kanvas, asal di titik asal layer). Transform layer berlaku seperti pada media: kanvas = posisi + rotasi * skala * (lokal - anchor). `LayerSpace` (animation) = konversi dua arah yang sama persis dengan renderer; dipakai pen tool.
- Render: `ShapeRasterizer` menggambar bentuk ke bitmap lewat Canvas/Skia (batas = kotak path + setengah garis tepi, hingga 2x piksel kanvas, maks 1536 px), lalu diunggah sebagai tekstur 2D dan digambar dengan jalur yang sama dengan gambar: kuad ditaruh di (offX, offY) pada ruang lokal sehingga posisi/skala/rotasi/anchor/opasitas tetap dikerjakan GPU tanpa rasterisasi ulang. Rasterisasi ulang hanya saat path/warna berubah, di thread mesin, permintaan beruntun digabung (`CompositionPlayer.updateShapes`).
- Pen tool (`PenOverlay`): gestur dihitung sendiri (posisi jari turun, bukan posisi setelah melewati touch slop) supaya titik jatuh tepat di jari. Semua operasi dipanggil lewat `dragStart/dragMove/dragEnd` (op diterapkan ke daftar layer dasar gestur, jadi idempoten) sehingga satu gestur = satu langkah urungkan.
- Belum ada: keyframe pada isi bentuk (warna, path morph), trim path, boolean antar-bentuk, pemilih warna bebas.

## Editor teks (Tahap 9)
- Modul `text` (murni, tanpa Android): `TextDoc` = isi + gaya satu blok teks (font sistem, tebal/miring, ukuran px kanvas, isi dan garis tepi ARGB, rata, spasi baris, spasi huruf em, `boxWidth` 0 = lebar otomatis). `TextDoc.sanitize` membersihkan input (CRLF, tab, karakter kendali; maks 2000 karakter dan 100 baris) dan `isValid()` dipakai `DocValidator`. `renderBounds` = kotak gambar dari ukuran blok hasil tata letak.
- `LayerDoc.text` terisi untuk layer teks (`mediaId` kosong, `inUs` = 0, durasi bebas seperti gambar); `shape` dan `text` tidak boleh terisi bersamaan. `ProjectDoc` formatVersion 6. `VexArchive.extractMedia` mempertahankan layer bentuk dan teks walau media hilang.
- Ruang lokal: blok teks berpusat di (0,0), jadi anchor/posisi/skala/rotasi memakai rumus yang sama dengan media dan bentuk (`LayerSpace`).
- Render: `TextLayoutEngine` (renderer) menyusun `StaticLayout` (lebar otomatis = baris terpanjang, atau `boxWidth`), dipakai bersama oleh `TextRasterizer` (menggambar isi lalu garis tepi bulat ke bitmap, hingga 2x piksel kanvas, maks 2048 px) dan editor (bingkai layer terpilih via `TextLayoutEngine.frame`, di-cache per ukuran blok). Hasilnya `ShapeRaster` yang sama dengan layer bentuk, sehingga memakai slot tekstur 2D dan jalur gambar yang sama; rasterisasi ulang hanya saat isi/gaya berubah, di thread mesin, permintaan beruntun digabung (`CompositionPlayer.updateTexts`).
- Operasi: `TextOps` (timeline) murni dan idempoten terhadap daftar dasar gestur; nilai dipotong ke rentang sah. Mengganti teks mengganti nama layer hanya bila namanya masih nama otomatis dari teks lama.
- UI: `TextPanel`. Slider memakai pola gestur; mengetik = satu gestur yang ditutup setelah jeda 0,7 detik atau saat fokus hilang. `ColorControl` (10 warna + rona/saturasi/kecerahan) dipakai juga oleh `ShapePanel`.
- Belum ada: font kustom, keyframe pada isi/warna/ukuran teks, animasi per huruf, gaya campuran dalam satu layer, teks pada path.

## Masking (Tahap 10)
- Model (modul `vector`, murni): `MaskDoc` = path (ruang lokal layer, selalu diperlakukan tertutup), `MaskMode` (ADD, SUBTRACT, INTERSECT), `inverted`, `feather` (px, lebar peralihan tepi), `opacity` 0..1, `expansion` (px, negatif = menyusut), `enabled`. `isActive` = aktif dan minimal 3 titik. `MaskMath` mendefinisikan aturan gabung yang dites: mulai dari cakupan 0 bila mask aktif pertama ADD, selain itu 1; ADD = c+e-ce, SUBTRACT = c(1-e), INTERSECT = c*e; opasitas pada INTERSECT = (1-o)+o*s supaya opasitas 0 tidak berpengaruh.
- `LayerDoc.masks` (maks 8, id unik per layer, divalidasi `DocValidator`), `ProjectDoc` formatVersion 7. Berlaku untuk layer media, bentuk, dan teks; split/duplikat layer menyalin mask.
- Operasi: `MaskOps` (timeline), murni dan idempoten terhadap daftar dasar gestur; `MaskOps.create` menaruh mask baru di pusat bingkai layer (60% ukurannya).
- Render: `MaskRasterizer` menggambar tiap mask (path dalam piksel bitmap; feather dengan `BlurMaskFilter`, perluasan dengan stroke tambah/hapus) lalu menggabungkannya dengan mode campur Canvas (ADD = SRC_OVER, SUBTRACT = DST_OUT, INTERSECT = DST_IN) menjadi satu bitmap alfa yang menutupi persegi gambar layer di ruang lokal (media: aspect-fit di kanvas; bentuk/teks: hasil raster, jadi mask dibangun ulang saat isinya berubah). Bitmap diunggah sebagai tekstur kedua; program shader bervarian `*_MASK` mengalikan warna layer dengan `texture2D(uMask, vMask).a`, `vMask = aPos*0.5+0.5` (baris pertama bitmap = tepi atas persegi). Karena mask hidup di ruang lokal, transform dan keyframe layer tidak memerlukan rasterisasi ulang. `CompositionPlayer.updateMasks` menggabungkan permintaan beruntun.
- Pen tool: `PenOverlay` kini menyunting path apa pun lewat `path` + `editPath` + `closeOp` (path bentuk lewat `ShapeOps`, path mask lewat `MaskOps`). `EditorScreen` memilih sasaran lewat `penOnMask`.
- UI: `MaskPanel`; garis tepi mask digambar `PreviewOverlay`.
- Belum ada: keyframe pada mask, track matte (layer sebagai mask), mask per-frame dari video.

