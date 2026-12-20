#!/bin/sh
# Jalankan sekali setelah git init / sebelum push agar gradlew tercatat executable di Git.
chmod +x gradlew
git update-index --chmod=+x gradlew 2>/dev/null || true
echo "gradlew sekarang executable."
