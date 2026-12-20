#!/usr/bin/env bash
# Membuat keystore rilis. Jalankan sekali, lalu SIMPAN CADANGANNYA di tempat aman:
# kehilangan keystore = tidak bisa lagi merilis pembaruan untuk aplikasi yang sama.
set -euo pipefail
OUT="${1:-vexmotion-release.jks}"
if [ -e "$OUT" ]; then echo "Berkas $OUT sudah ada, tidak ditimpa." >&2; exit 1; fi
keytool -genkeypair -v -keystore "$OUT" -alias vexmotion \
  -keyalg RSA -keysize 4096 -validity 10000
echo
echo "Selesai: $OUT"
echo "Langkah berikutnya: salin keystore.properties.example menjadi keystore.properties dan isi kata sandinya."
