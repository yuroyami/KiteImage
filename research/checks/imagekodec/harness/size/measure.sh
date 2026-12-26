#!/bin/bash
# Builds the size probes and prints what each one weighs. Usage: measure.sh <bench dir> <out.tsv> [js wasm linux jvm]   (PROBES="basic" for some only)
B=$1; OUT=$2; shift 2; S=$B/imagekodec-src; N=$B/node-tools/node_modules/.bin; W=$B/size-work; mkdir -p $W; cd $S
row() { printf 'size\t%s\t%s\t%s\t%s\n' "$1" "$2" "$3" "$4" >> $OUT; }      # target, probe, what, bytes
for t in ${@:-js wasm linux jvm}; do for p in ${PROBES:-empty jpeg basic decode loader loaderheic}; do
  m=size-$p-$t
  case $t in
    js) ./kotlin task :$m:linkJs > $B/logs/$m.log 2>&1 || { echo "$m failed"; continue; }
      f=build/artifacts/CompiledWebArtifact/${m}jsrelease/kotlin-output; row js $p mjs-total $(find $f -name "*.mjs" -printf "%s\n" | awk "{s+=\$1} END {print s}")
      $N/esbuild $f/$m.mjs --bundle --minify --format=esm --platform=node --outfile=$W/$m.js --log-level=error
      row js $p minified $(stat -c %s $W/$m.js); row js $p minified-gzip $(gzip -9 -c $W/$m.js | wc -c); row js $p minified-brotli $(node -e "process.stdout.write(require('zlib').brotliCompressSync(require('fs').readFileSync('$W/$m.js')))" | wc -c);;
    wasm) ./kotlin task :$m:buildWasmJsAppWasmJsRelease > $B/logs/$m.log 2>&1 || { echo "$m failed"; continue; }
      f=build/artifacts/CompiledWebArtifact/${m}wasmJsrelease/kotlin-output; row wasm $p wasm $(stat -c %s $f/$m.wasm)
      $N/wasm-opt -Oz --all-features --closed-world --type-ssa -Oz $f/$m.wasm -o $W/$m.wasm 2>$B/logs/$m.opt.log || $N/wasm-opt -Oz --all-features $f/$m.wasm -o $W/$m.wasm
      row wasm $p opt $(stat -c %s $W/$m.wasm); row wasm $p opt-gzip $(gzip -9 -c $W/$m.wasm | wc -c); row wasm $p opt-brotli $(node -e "process.stdout.write(require('zlib').brotliCompressSync(require('fs').readFileSync('$W/$m.wasm')))" | wc -c);;
    linux) ./kotlin task :$m:linkLinuxX64Release > $B/logs/$m.log 2>&1 || { echo "$m failed"; continue; }
      f=build/tasks/_${m}_linkLinuxX64Release/$m.kexe; cp $f $W/$m; strip $W/$m; row linux $p stripped $(stat -c %s $W/$m); row linux $p stripped-gzip $(gzip -9 -c $W/$m | wc -c);;
    jvm) ./kotlin build -p jvm -m $m > $B/logs/$m.log 2>&1 || { echo "$m failed"; continue; }
      ls -d build/tasks/_${m}_* >> $B/logs/$m.log;;
  esac
done; done
