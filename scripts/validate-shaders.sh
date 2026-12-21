#!/usr/bin/env bash
# Memeriksa semua shader efek sebagai GLSL ES 1.00 (yang dipakai OpenGL ES 2.0 di HP) dengan glslangValidator.
# Berkas dibuat oleh tes unit: ./gradlew :effects:testDebugUnitTest  ->  effects/build/shaders/*.frag
# Pemasangan: sudo apt-get install glslang-tools
set -euo pipefail
dir="${1:-effects/build/shaders}"
shopt -s nullglob
files=("$dir"/*.frag)
if [ ${#files[@]} -eq 0 ]; then echo "Tidak ada shader di $dir. Jalankan dulu: ./gradlew :effects:testDebugUnitTest" >&2; exit 2; fi
bad=0
for f in "${files[@]}"; do
  if ! out=$(glslangValidator -S frag "$f" 2>&1); then echo "== $f"; echo "$out"; bad=1; fi
done
[ -f "$dir/pass.vert" ] && { glslangValidator -S vert "$dir/pass.vert" >/dev/null || bad=1; }
[ $bad -eq 0 ] && echo "Semua ${#files[@]} shader lolos (GLSL ES 1.00)."
exit $bad
