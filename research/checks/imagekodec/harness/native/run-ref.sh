#!/bin/bash
# The native decoders on every image, one thread, full size and for a 400 pixel wide target. Usage: run-ref.sh <bench dir> <out.tsv>
B=$1; OUT=$2; R=$B/harness/native/ref
echo "# $(date -u) load: $(cut -d' ' -f1-3 /proc/loadavg)" >> $OUT
for f in $B/images/*.jpg $B/images/*.png $B/images/*.webp $B/images/*.avif $B/images/*.jxl $B/images/*.heic; do
  n=$(basename $f); [ $n = pug.heic ] && continue
  $R $f 0 2500 >> $OUT 2>> $OUT.err
  case $n in *.jpg|*lossy.webp|*lossless.webp) $R $f 400 2500 >> $OUT 2>> $OUT.err;; esac
  case $n in *.avif) $R $f 0 2500 gav1 >> $OUT 2>> $OUT.err;; esac
done
echo "# done $(date -u)" >> $OUT
