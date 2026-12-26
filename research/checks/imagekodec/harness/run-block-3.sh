#!/bin/bash
# Memory and behaviour, no timings: may run beside a build.
B=$(cd "$(dirname "$0")/.." && pwd)
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"
java -Xmx3g -cp "$CP" Checks probe $B/images '.*[a-z0-9]' > $B/results/checks-probe.tsv 2>&1
java -Xmx3g -cp "$CP" Checks probe $B/images-exif >> $B/results/checks-probe.tsv 2>&1
java -Xmx4g -cp "$CP" Checks prefix $B/images '(fjord|screen|icon|pan-60f|pug|iphone).*' > $B/results/checks-prefix.tsv 2>&1
bash $B/harness/jvm/run-heap.sh $B $B/results/jvm-heap.tsv
