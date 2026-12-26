#!/bin/bash
# ImageKodec as JS and as Wasm in headless Chrome against the browser's own decoder. Usage: run-web.sh <bench dir> <out.tsv>
B=$1; OUT=$2; W=$B/web; H=$B/harness/web; A=$B/imagekodec-src/build/artifacts/CompiledWebArtifact
mkdir -p $W $B/tmp-profiles
ln -sfn $B/images $W/images; cp $H/decode.html $H/skia.html $W/
rm -rf $W/js $W/wasm; cp -r $A/bench-jsjsrelease/kotlin-output $W/js; cp -r $A/bench-wasmwasmJsrelease/kotlin-output $W/wasm
node $H/serve.mjs $W 8093 & S=$!; trap "kill $S" EXIT; sleep 1
page() { PROFILE_DIR=$B/tmp-profiles node $H/chrome.mjs "http://127.0.0.1:8093/$1" ${2:-900}; }
echo "# $(date -u) $(google-chrome --version) load: $(cut -d' ' -f1-3 /proc/loadavg)" >> $OUT
ALL=$(cd $B/images && ls | grep -v "^_\|work\|300f\|-opt\|rst" | tr '\n' ',')
page "decode.html?lib=native&mode=support&cases=$ALL" >> $OUT
page "decode.html?lib=native&mode=anim&cases=pan-60f.gif,pan-60f.webp,pan-60f.avif" >> $OUT
STILLS="fjord-1080-base.jpg:full,fjord-1080-base.jpg:w400,fjord-1080-prog.jpg:full,fjord12-base.jpg:full,fjord12-base.jpg:w400,fjord-1080.png:full,fjord-1080.png:w400,screen-phone.png:full,screen-phone.png:w400,flower-alpha.png:full,fjord-1080-lossy.webp:full,fjord-1080-lossy.webp:w400,fjord-1080-lossless.webp:full,fjord-1080.avif:full,fjord-1080.avif:w400"
MORE=",fjord-1080-d1.jxl:full,fjord-1080.heic:full,iphone.heic:full,pan-60f.gif:animstream,pan-60f.webp:animstream"
page "decode.html?lib=native&cases=$STILLS&warm=1500&measure=2500" >> $OUT
for l in js wasm; do page "decode.html?lib=$l&cases=$STILLS$MORE&warm=4000&measure=3000" >> $OUT; done
for l in js wasm native; do for c in fjord-1080-base.jpg:full fjord-1080-lossy.webp:full screen-phone.png:full; do for i in 1 2 3; do page "decode.html?lib=$l&mode=curve&runs=10&cases=$c" 120 | grep curve >> $OUT; done; done; done
echo "# done $(date -u)" >> $OUT
