#!/bin/bash
# Cold starts, probes, colour conversion, the area filter alone, throughput with one and four threads. Nothing else may run at the same time.
B=$(cd "$(dirname "$0")/.." && pwd)
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"
O=$B/results/jvm-extra.tsv
echo "# $(date -u) -Xms2g -Xmx2g" >> $O
st() { java -Xms2g -Xmx2g -Ddims=$1 -cp "$CP" Bench steady $2 $3 $B/images/$4 ${5:-4000} ${6:-3000} 2>>$O.err >> $O; }
for f in fjord-1080-base.jpg fjord-1080-prog.jpg; do st 1080x1350 ik w540 $f; done
for f in fjord-1080-base.jpg fjord12-base.jpg fjord-1080.png fjord-1080-lossy.webp fjord-1080.avif fjord-1080-d1.jxl iphone.heic pan-60f.gif pan-60f.webp; do st 1080x1350 ik probe $f 2000 1500; done
st 4032x3024 ik srgb iphone.heic 12000 7000
st 4032x3024 ik full iphone.heic 12000 7000
st 4032x3024 ik grid4 iphone.heic 12000 7000
for v in scale fastscaleV; do st 1080x2400 ik ${v}400 screen-phone.png 3000 2500; st 4000x3000 ik ${v}400 fjord12-lossy.webp 3000 2500; st 1080x1350 ik ${v}540 fjord-1080-base.jpg 3000 2500; st 1080x1350 ik ${v}1000 fjord-1080-base.jpg 3000 2500; done
st 1080x2400 ik toskia screen-phone.png 3000 2500
st 1080x1350 skia w400q fjord-1080-base.jpg
st 1080x2400 skia w400q screen-phone.png
for t in 1 4; do for l in ik skia; do java -Xms4g -Xmx4g -Ddims=1080x1350 -cp "$CP" Bench par $l full $B/images/fjord-1080-base.jpg $t >> $O 2>>$O.err; done; done
bash $B/harness/jvm/run-cold.sh $B $B/results/jvm-cold.tsv 15 8
TAG=c1 ONLYIK=1 bash $B/harness/jvm/run-cold.sh $B $B/results/jvm-cold.tsv 7 8 -XX:TieredStopAtLevel=1
TAG=int ONLYIK=1 bash $B/harness/jvm/run-cold.sh $B $B/results/jvm-cold.tsv 2 2 -Xint
