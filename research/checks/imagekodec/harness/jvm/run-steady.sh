#!/bin/bash
# Steady-state matrix on the JVM, one process per (library, operation, file). Usage: run-steady.sh <bench dir> <out.tsv> [filter]
B=$1; OUT=$2; FILTER=${3:-.}
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
J=${JAVA:-java}
CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"
FLAGS="-Xms2g -Xmx2g"
run() { # dims warm measure file libs ops
  local dims=$1 warm=$2 meas=$3 file=$4 libs=$5 ops=$6
  for lib in $libs; do for op in $ops; do
    echo "$lib $op $file" | grep -qE "$FILTER" || continue
    $J $FLAGS -Ddims=$dims -cp "$CP" Bench steady $lib $op $B/images/$file $warm $meas 2>>$OUT.err | tee -a $OUT
  done; done
}
echo "# $(date -u) $($J -version 2>&1 | sed -n 2,3p | tr '\n' ' ') flags: $FLAGS load: $(cut -d' ' -f1-3 /proc/loadavg)" >> $OUT
for f in fjord-1080-base.jpg forest-1080-base.jpg pug-1080-base.jpg fjord-1080-prog.jpg forest-1080-prog.jpg pug-1080-prog.jpg fjord-1080-444.jpg; do run 1080x1350 5000 4000 $f "ik skia imageio" "full w400"; done
for f in fjord12-base.jpg forest12-base.jpg fjord12-prog.jpg; do run 4000x3000 9000 6000 $f "ik skia imageio" "full w400"; done
run 1080x1350 5000 4000 fjord-1080.png "ik skia imageio" "full w400"
run 1080x2400 5000 4000 screen-phone.png "ik skia imageio" "full w400"
run 2560x1440 5000 4000 screen-desktop.png "ik skia imageio" "full w400"
run 2268x1512 6000 5000 flower-alpha.png "ik skia imageio" "full w400"
run 512x512 4000 3000 icon-alpha.png "ik skia imageio" "full w128"
for f in fjord-1080-lossy.webp forest-1080-lossy.webp fjord-1080-lossless.webp; do run 1080x1350 6000 4000 $f "ik skia" "full w400"; done
run 1080x2400 6000 4000 screen-phone-lossless.webp "ik skia" "full w400"
run 4000x3000 12000 7000 fjord12-lossy.webp "ik skia" "full w400"
for f in fjord-1080.avif forest-1080.avif fjord-1080-10bit.avif; do run 1080x1350 9000 5000 $f "ik" "full w400"; done
run 4000x3000 15000 9000 fjord12.avif "ik" "full w400"
for f in fjord-1080-d1.jxl fjord-1080-lossless.jxl fjord-1080-recompressed.jxl; do run 1080x1350 9000 5000 $f "ik" "full w400"; done
run 4000x3000 15000 9000 fjord12-d1.jxl "ik" "full w400"
run 1080x1350 9000 5000 fjord-1080.heic "ik" "full w400"
run 4032x3024 15000 9000 iphone.heic "ik" "full w400 grid4 thumb"
for f in pan-60f.gif pan-60f-opt.gif pan-60f.webp pan-60f.avif; do run 480x270 6000 4000 $f "ik skia imageio" "animstream"; done
echo "# done $(date -u)" >> $OUT
