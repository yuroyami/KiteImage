#!/bin/bash
# The hand-off of pixels to Skia in Chrome, and Skia's own decoder on the page's thread. Usage: run-skia.sh <bench dir> <out.tsv>
B=$1; OUT=$2; W=$B/web; H=$B/harness/web; A=$B/imagekodec-src/build/artifacts/CompiledWebArtifact
mkdir -p $W $B/tmp-profiles; ln -sfn $B/images $W/images; cp $H/skia.html $W/
rm -rf $W/skia-js $W/skia-wasm; cp -r $A/bench-skia-jsjsrelease/kotlin-output $W/skia-js; cp -r $A/bench-skia-wasmwasmJsrelease/kotlin-output $W/skia-wasm
for d in skia-js skia-wasm; do unzip -q -o $B/downloads/skiko-web/skiko-js-runtime.jar "*.mjs" "*.wasm" -d $W/$d; done
# The JS build imports the runtime from beside three of its own modules: point those at one copy.
for d in $(cd $W/skia-js && grep -rlE "\./(skiko|js-skiko-reexport-symbols)\.mjs" skiko-kjs | xargs -n1 dirname | sort -u); do
  for f in skiko js-skiko-reexport-symbols; do echo "export * from '/skia-js/$f.mjs'" > $W/skia-js/$d/$f.mjs; done
done
node $H/serve.mjs $W 8094 & S=$!; trap "kill $S" EXIT; sleep 1
echo "# $(date -u) $(google-chrome --version)" >> $OUT
for l in js wasm; do PROFILE_DIR=$B/tmp-profiles node $H/chrome.mjs "http://127.0.0.1:8094/skia.html?lib=$l" 600 >> $OUT; done
