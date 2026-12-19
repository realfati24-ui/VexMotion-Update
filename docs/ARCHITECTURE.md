# Arsitektur VEXMOTION

Aturan dependensi (modul bawah tidak boleh mengimpor modul di atasnya; dipaksa lewat deklarasi dependensi Gradle):

    app -> editor, project, export, media, ui-components
    editor -> timeline, renderer, effects, animation, media, audio, ui-components
    timeline -> animation, project, core
    renderer -> effects, animation, media, core
    export -> renderer, audio, media, core
    effects, animation, media, audio, project -> core

Keputusan: minSdk 26, target 35, GLES 3.0, MediaCodec/MediaMuxer (tanpa FFmpeg di awal), MOV dan Vulkan ditunda.

## Penyimpanan proyek (Tahap 3)
- Sumber kebenaran: berkas `files/projects/{uuid}.vex` (JSON berversi: `format`, `formatVersion`, metadata proyek). Ditulis atomik (tmp, fsync, rename).
- Room (`vexmotion.db`) hanya indeks untuk dashboard; `syncIndex()` membangun ulang indeks dari disk saat startup dan membuang sisa `.tmp`.
- Impor selalu membuat proyek baru dengan ID baru. Format yang lebih baru dari aplikasi ditolak dengan pesan jelas.
- `AutosaveManager`: debounce 2 detik, `flush()` saat editor ditutup. Mulai dipakai editor di Tahap 4-5.
- Tahap 4 akan menambah referensi media; saat itu .vex menjadi kontainer zip (project.json + aset) dengan pembaca yang tetap menerima .vex JSON lama.
