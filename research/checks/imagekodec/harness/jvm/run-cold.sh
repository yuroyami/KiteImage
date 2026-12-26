#!/bin/bash
# First decodes of fresh processes. Usage: run-cold.sh <bench dir> <out.tsv> <repeats> <runs per process> [extra java flags]
# Every line has the times of the first <runs> decodes of one process; the first one includes class loading and,
# for Skia, the load of its native library unless the case says "preloaded" (as in an app that already draws with it).
B=$1; OUT=$2; N=$3; R=$4; shift 4
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
J=${JAVA:-java}
CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"
echo "# $(date -u) flags: -Xmx2g $* repeats=$N" >> $OUT
one() { # dims file lib op preload
  for i in $(seq $N); do $J -Xmx2g "$EXTRA" -Ddims=$1 -Dpreload=$5 -cp "$CP" Bench curve $3 $4 $B/images/$2 $R 2>>$OUT.err | sed "s/^curve/curve\t$TAG preload=$5/" >> $OUT; done
}
TAG=${TAG:-default}; EXTRA=${1:--Dx=1}
for f in ${FILES:-fjord-1080-base.jpg fjord-1080-prog.jpg screen-phone.png fjord-1080-lossy.webp}; do
  d=1080x1350; [ $f = screen-phone.png ] && d=1080x2400
  one $d $f ik full false
  [ -n "$ONLYIK" ] && continue
  one $d $f skia full false
  one $d $f skia full true
  case $f in *.webp) ;; *) one $d $f imageio full false;; esac
done
echo "# done $(date -u)" >> $OUT
