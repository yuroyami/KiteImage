#!/bin/bash
# Smallest -Xmx (MiB, serial GC with a 2 MiB young generation) at which one decode in a fresh JVM succeeds.
# Usage: run-heap.sh <bench dir> <out.tsv>. The probe line of the same file gives the fixed cost of the process and the input.
B=$1; OUT=$2
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
J=${JAVA:-java}
CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"
works() { $J -XX:+UseSerialGC -Xmn2m -Xms$1m -Xmx$1m -Ddims=$2 -cp "$CP" Bench once ik $3 $B/images/$4 2>/dev/null | grep -q '^ok'; }
search() { # dims op file
  local lo=5 hi=1024
  works $hi $1 $2 $3 || { echo -e "heap\tik\t$2\t$3\t$1\tmore than $hi" >> $OUT; return; }
  while [ $((hi - lo)) -gt 1 ]; do local m=$(((lo + hi) / 2)); if works $m $1 $2 $3; then hi=$m; else lo=$m; fi; done
  echo -e "heap\tik\t$2\t$3\t$1\t$hi" >> $OUT
}
echo "# $(date -u) serial GC, -Xmn2m" >> $OUT
while read -r dims file ops; do [ -z "$dims" ] && continue; for op in $ops; do search $dims $op $file; done; done <<'CASES'
4000x3000 fjord12-base.jpg probe full w400 w1000
4000x3000 fjord12-prog.jpg full w400
1080x1350 fjord-1080-base.jpg probe full w400
1080x1350 fjord-1080-prog.jpg full
1080x1350 fjord-1080.png probe full
1080x2400 screen-phone.png probe full
2268x1512 flower-alpha.png probe full
4000x3000 fjord12-lossy.webp probe full w400
1080x1350 fjord-1080-lossless.webp probe full
4000x3000 fjord12.avif probe full w400
4000x3000 fjord12-d1.jxl probe full w400
4032x3024 iphone.heic probe full w400
480x270 pan-60f.gif probe anim animstream
480x270 pan-300f.gif probe anim animstream
480x270 pan-60f.webp probe anim animstream
480x270 pan-60f.avif probe anim animstream
CASES
echo "# done $(date -u)" >> $OUT
