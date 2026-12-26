#!/bin/bash
# The whole ART matrix: steady state with the JIT and ahead-of-time code, cold starts, and what fits a phone's heap.
# Usage: run-art-all.sh <bench dir> <out.tsv> [steady|cold|heap ...]
B=$1; OUT=$2; shift 2; A=$B/harness/art/run-art.sh; export HEAPSTART=16m HEAPMAX=512m
echo "# $(date -u) ART of Android 12, x86_64 load: $(cut -d' ' -f1-3 /proc/loadavg)" >> $OUT
st() { for m in ${MODES:-jit aot}; do $A $B $m steady $2 /data/images/$1 $3 $4 ${5:-3000} ${6:-2500} 5 2>>$OUT.err | grep "^steady" >> $OUT; done; }
for w in ${@:-steady cold heap}; do case $w in
 steady)
  for f in fjord-1080-base.jpg pug-1080-base.jpg fjord-1080-prog.jpg fjord-1080.png fjord-1080-lossy.webp fjord-1080-lossless.webp fjord-1080.avif; do st $f full 1080 1350; st $f w400 1080 1350; done
  st fjord12-base.jpg full 4000 3000; st fjord12-base.jpg w400 4000 3000
  st screen-phone.png full 1080 2400; st screen-phone.png w400 1080 2400; st flower-alpha.png full 2268 1512; st screen-phone-lossless.webp full 1080 2400
  st fjord-1080-d1.jxl full 1080 1350; st fjord-1080.heic full 1080 1350; st iphone.heic full 4032 3024 4000 4000; st fjord12-lossy.webp full 4000 3000 4000 4000
  st pan-60f.gif animstream 480 270; st pan-60f.webp animstream 480 270; st pan-60f.avif animstream 480 270;;
 cold)
  for i in 1 2 3 4 5 6 7 8 9; do for m in jit aot; do for c in "fjord-1080-base.jpg 1080 1350" "fjord-1080-prog.jpg 1080 1350" "screen-phone.png 1080 2400" "fjord-1080-lossy.webp 1080 1350" "fjord-1080.avif 1080 1350"; do
   set -- $c; $A $B $m curve full /data/images/$1 $2 $3 8 2>>$OUT.err | grep "^curve" >> $OUT; done; done; done
  for i in 1 2; do for c in "fjord-1080-base.jpg 1080 1350" "screen-phone.png 1080 2400" "fjord-1080-lossy.webp 1080 1350"; do set -- $c; $A $B int curve full /data/images/$1 $2 $3 2 2>>$OUT.err | grep "^curve" >> $OUT; done; done;;
 heap)
  for c in "fjord12-base.jpg full" "fjord12-prog.jpg full" "fjord12-lossy.webp full" "fjord12.avif full" "fjord12-d1.jxl full" "iphone.heic full" "fjord12-d1.jxl w400" "iphone.heic w400" "fjord12-base.jpg w400" "fjord-1080-d1.jxl full" "fjord-1080.avif full" "fjord-1080-base.jpg full"; do
   set -- $c; for h in 64 96 128 192 256 384 512; do r=$(HEAPMAX=${h}m $A $B aot curve $2 /data/images/$1 4000 3000 2 2>&1 | grep -c "^curve"); [ $r = 1 ] && { printf 'heap\tART\t%s\t%s\tfits=%s\n' $2 $1 $h >> $OUT; break; }; [ $h = 512 ] && printf 'heap\tART\t%s\t%s\tfits=no\n' $2 $1 >> $OUT; done; done;;
esac; done
echo "# done $(date -u)" >> $OUT
