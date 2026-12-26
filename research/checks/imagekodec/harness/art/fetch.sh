#!/bin/bash
# Fetches the x86_64 modules of Android 12 (AOSP, Apache-2.0) that a bare ART needs, from AOSP's own prebuilts. Usage: fetch.sh <dir>
set -e
D=$1; mkdir -p $D/apex $D/syslib; cd $D
R=https://android.googlesource.com/platform
get() { [ -s "$2" ] || curl -sS -f -m 300 "$1?format=TEXT" | base64 -d > "$2"; ls -la "$2"; }
get $R/packages/modules/ArtPrebuilt/+/refs/heads/android12-release/com.android.art-x86_64.apex apex/com.android.art.apex
for m in runtime i18n tzdata conscrypt; do
  get $R/prebuilts/runtime/+/refs/heads/android12-release/mainline/$m/apex/com.android.$m-x86_64.apex apex/com.android.$m.apex
done
for p in platform/impl/x86_64 platform/test-exports/x86_64/lib; do
  curl -sS -f -m 60 "$R/prebuilts/runtime/+/refs/heads/android12-release/mainline/$p/?format=TEXT" | base64 -d | awk '$2=="blob"{print $4}' | while read -r f; do
    get "$R/prebuilts/runtime/+/refs/heads/android12-release/mainline/$p/$f" "syslib/$f"
  done
done
get $R/prebuilts/vndk/v31/+/refs/heads/main/x86_64/arch-x86_64/shared/vndk-sp/libz.so syslib/libz.so
