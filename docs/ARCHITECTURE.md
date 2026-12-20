# Arsitektur VEXMOTION

Aturan dependensi (modul bawah tidak boleh mengimpor modul di atasnya; dipaksa lewat deklarasi dependensi Gradle):

    app -> editor, project, export, media, ui-components
    editor -> timeline, project, renderer, effects, animation, media, audio, ui-components
    timeline -> animation, project, core
    renderer -> effects, animation, media, core
    export -> renderer, audio, media, core
    effects, animation, media, audio -> core
    project -> core, animation (api)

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
  Interpolasi sebuah keyframe berlaku untuk segmen menuju keyframe berikutnya. Editor kurva Bezier kustom dan motion path masuk Tahap 7.
- `Transform` per layer (`LayerDoc.transform`, formatVersion 4; v1-v3 tetap terbaca): posisi X/Y, skala X/Y, rotasi, opasitas, anchor X/Y.
  Satuan: piksel kanvas, asal di tengah, Y ke bawah; rotasi searah jarum jam; skala 1 = 100%.
- Waktu keyframe = waktu timeline absolut. Memindahkan layer menggeser keyframe-nya; trim tidak menggeser; pisah/duplikat menyalin transform (animasi tetap kontinu).
- Mengubah properti yang sudah beranimasi di waktu tanpa keyframe otomatis membuat keyframe (auto-key); properti statis hanya berubah nilainya.
- Renderer: matriks tiap layer = NDC * posisi * rotasi * skala * (-anchor) * ukuran aspect-fit, opasitas dikalikan di fragment shader (premultiplied alpha), scissor ke kanvas.
  `CompositionPlayer.updateTransforms` memperbarui transform tanpa menghentikan pemutaran atau membuka ulang decoder, sehingga slider dan geser di preview langsung terlihat.
- Belum ada: keyframe warna (butuh layer shape/teks, Tahap 8-9) dan properti mask (Tahap 10).
