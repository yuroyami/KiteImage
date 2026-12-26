#!/bin/bash
# The area filter alone: the library's against the two prototypes of FastBox.java, in interleaved rounds, one JVM per run.
# Every run is written, with the load of the machine at its end. Usage: run-filter.sh <bench dir> <out.tsv> [rounds]
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
B=$1; OUT=$2; N=${3:-5}; CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"
for r in $(seq $N); do
  while read dims width file; do
    for v in scale fastscale fastscaleV; do
      line=$(java -Xms2g -Xmx2g -Ddims=$dims -cp "$CP" Bench steady ik $v$width $B/images/$file 3000 2500 2>/dev/null </dev/null)
      printf '%s\tround=%s\tload=%s\n' "$line" $r "$(cut -d' ' -f1 /proc/loadavg)" >> $OUT
    done
  done <<LIST
1080x2400 400 screen-phone.png
4000x3000 400 fjord12-lossy.webp
1080x1350 540 fjord-1080-base.jpg
1080x1350 1000 fjord-1080-base.jpg
LIST
done
