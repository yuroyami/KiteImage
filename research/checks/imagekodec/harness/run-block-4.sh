#!/bin/bash
# The faster-loop prototypes against the original on the JVM and on ART, a second round for three noisy ART cases,
# how soon a cancelled decode stops, and where the time goes. Nothing else may run at the same time.
B=$(cd "$(dirname "$0")/.." && pwd)
unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
O=$B/results/prototypes.tsv
cp_of() { echo "$B/harness/jvm/classes:$(ls $B/harness/$1/*.jar | tr '\n' ':')"; }
echo "# $(date -u) load: $(cut -d' ' -f1-3 /proc/loadavg)" >> $O
CASES="fjord-1080-base.jpg:1080x1350 fjord-1080-prog.jpg:1080x1350 fjord12-base.jpg:4000x3000 fjord-1080.png:1080x1350 screen-phone.png:1080x2400 flower-alpha.png:2268x1512 fjord-1080-lossless.webp:1080x1350 screen-phone-lossless.webp:1080x2400"
for c in $CASES; do f=${c%%:*}; d=${c##*:}
  for v in jars jars-fast; do java -Xms2g -Xmx2g -Ddims=$d -cp "$(cp_of $v)" Bench steady ik full $B/images/$f 5000 3500 2>>$O.err | sed "s/^steady\t/steady\tjvm-$v\t/" >> $O; done
  for m in jit fastjit; do $B/harness/art/run-art.sh $B $m steady full /data/images/$f ${d%%x*} ${d##*x} 3000 2500 5 2>>$O.err | grep "^steady" >> $O; done
done
for c in fjord-1080-base.jpg:1080x1350 screen-phone.png:1080x2400 fjord-1080-lossless.webp:1080x1350; do f=${c%%:*}; d=${c##*:}
  for m in aot fastaot; do $B/harness/art/run-art.sh $B $m steady full /data/images/$f ${d%%x*} ${d##*x} 3000 2500 5 2>>$O.err | grep "^steady" >> $O; done; done
MODES=aot; for c in fjord-1080-base.jpg fjord-1080-lossy.webp fjord-1080.avif; do $B/harness/art/run-art.sh $B aot steady full /data/images/$c 1080 1350 3000 2500 5 2>>$O.err | grep "^steady" >> $B/results/art.tsv; done
java -Xmx3g -cp "$(cp_of jars)" Checks cancel $B/images '(fjord-1080-(base|prog).jpg|fjord12-base.jpg|fjord-1080.png|screen-phone.png|fjord-1080-(lossy|lossless).webp|fjord12-lossy.webp|fjord-1080.avif|fjord-1080-d1.jxl|fjord12-d1.jxl|fjord-1080.heic|iphone.heic|pan-60f.gif|pan-60f.webp|pan-60f.avif)' > $B/results/checks-cancel.tsv 2>&1
bash $B/harness/jvm/profile.sh $B $B/results/jvm-profile.txt full:fjord-1080-base.jpg:1080x1350 full:fjord-1080.png:1080x1350 full:fjord-1080-lossy.webp:1080x1350 full:fjord-1080-lossless.webp:1080x1350 full:fjord-1080.avif:1080x1350 full:fjord-1080-d1.jxl:1080x1350 full:fjord-1080.heic:1080x1350 animstream:pan-60f.gif:480x270 animstream:pan-60f.avif:480x270
echo "# done $(date -u)" >> $O
