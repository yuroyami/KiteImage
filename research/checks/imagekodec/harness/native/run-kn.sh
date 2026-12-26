#!/bin/bash
# ImageKodec as a linuxX64 release executable, on Kotlin/Native and in Node as JS and Wasm. Usage: run-kn.sh <bench dir> <out.tsv> <linux|node-js|node-wasm>
B=$1; OUT=$2; WHAT=$3; S=${SRC:-$B/imagekodec-src}/build
case $WHAT in
  linux) X="$S/tasks/_bench-linux_linkLinuxX64Release/bench-linux.kexe";;
  node-js) X="node $S/artifacts/CompiledWebArtifact/bench-jsjsrelease/kotlin-output/bench-js.mjs";;
  node-wasm) X="node $S/artifacts/CompiledWebArtifact/bench-wasmwasmJsrelease/kotlin-output/bench-wasm.mjs";;
esac
echo "# $(date -u) $WHAT ${SRC:+prototypes} load: $(cut -d' ' -f1-3 /proc/loadavg)" >> $OUT
st() { echo "$2 $1" | grep -qE "${FILTER:-.}" && $X steady $2 $B/images/$1 $3 $4 ${5:-3000} ${6:-3000} 5 2>>$OUT.err | sed "s/^steady\t[a-zA-Z0-9]*/steady\t$WHAT${SRC:+-fast}/" >> $OUT; }
for f in fjord-1080-base.jpg pug-1080-base.jpg fjord-1080-prog.jpg fjord-1080.png fjord-1080-lossy.webp fjord-1080-lossless.webp fjord-1080.avif; do st $f full 1080 1350; st $f w400 1080 1350; done
st fjord12-base.jpg full 4000 3000; st fjord12-base.jpg w400 4000 3000
st screen-phone.png full 1080 2400; st screen-phone.png w400 1080 2400; st flower-alpha.png full 2268 1512; st screen-phone-lossless.webp full 1080 2400
st fjord-1080-d1.jxl full 1080 1350; st fjord-1080-lossless.jxl full 1080 1350; st fjord-1080.heic full 1080 1350; st iphone.heic full 4032 3024 4000 4000
st fjord12-lossy.webp full 4000 3000 4000 4000; st pan-60f.gif animstream 480 270; st pan-60f.webp animstream 480 270; st pan-60f.avif animstream 480 270
for c in "fjord-1080-base.jpg 1080 1350" "fjord-1080-lossy.webp 1080 1350" "screen-phone.png 1080 2400"; do set -- $c; echo "curve full $1" | grep -qE "${FILTER:-.}" || continue
  for i in 1 2 3 4 5; do $X curve full $B/images/$1 $2 $3 10 2>>$OUT.err | sed "s/^curve\t[a-zA-Z0-9]*/curve\t$WHAT/" >> $OUT; done; done
echo "# done $(date -u)" >> $OUT
