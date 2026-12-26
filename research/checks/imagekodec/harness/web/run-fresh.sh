#!/bin/bash
# Each case in a page of its own, so that one image cannot spoil the optimised code of the next. Usage: run-fresh.sh <bench dir> <out.tsv>
B=$1; OUT=$2; W=$B/web; H=$B/harness/web
node $H/serve.mjs $W 8095 & S=$!; trap "kill $S" EXIT; sleep 1
echo "# $(date -u) one page for each case" >> $OUT
page() { PROFILE_DIR=$B/tmp-profiles node $H/chrome.mjs "http://127.0.0.1:8095/$1" 300 | grep "steady" >> $OUT; }
page "decode.html?lib=native&cases=fjord-1080-d1.jxl:full,fjord-1080-d1.jxl:w400,fjord12-d1.jxl:full&warm=1500&measure=2500"
for c in screen-phone.png:w400 fjord-1080-base.jpg:w400 fjord-1080-lossless.webp:full fjord-1080.avif:full pan-60f.gif:animstream fjord-1080-d1.jxl:full fjord-1080.png:w400 fjord-1080-lossy.webp:w400; do page "decode.html?lib=js&cases=$c&warm=4000&measure=4000"; done
