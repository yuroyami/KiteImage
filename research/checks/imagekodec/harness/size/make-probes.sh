#!/bin/bash
# Writes the size-probe app modules into the working copy of ImageKodec. Usage: make-probes.sh <working copy>
S=$1
body() { case $1 in
  empty) echo 'fun main() = println("empty")';;
  jpeg) echo 'import io.github.yuroyami.imagekodec.BenchSizeProbes
fun main() = println(BenchSizeProbes.jpeg(ByteArray(64) { it.toByte() }).width)';;
  basic) echo 'import io.github.yuroyami.imagekodec.BenchSizeProbes
fun main() = println(BenchSizeProbes.basic(ByteArray(64) { it.toByte() }).width)';;
  probe) echo 'import io.github.yuroyami.imagekodec.ImageKodec
fun main() = println(ImageKodec.probe(ByteArray(64) { it.toByte() }).width)';;
  basicavif) echo 'import io.github.yuroyami.imagekodec.BenchSizeProbes
fun main() = println(BenchSizeProbes.basicAvif(ByteArray(64) { it.toByte() }).width)';;
  basicjxl) echo 'import io.github.yuroyami.imagekodec.BenchSizeProbes
fun main() = println(BenchSizeProbes.basicJxl(ByteArray(64) { it.toByte() }).width)';;
  decode) echo 'import io.github.yuroyami.imagekodec.ImageKodec
fun main() = println(ImageKodec.decode(ByteArray(64) { it.toByte() }).width)';;
  loader) echo 'import io.github.yuroyami.imagekodec.*
fun main() {
    val d = ByteArray(64) { it.toByte() }
    println(ImageKodec.probe(d).width)
    println(ImageKodec.decodeDownscaledTo(d, 4, 4, applyOrientation = true, colorTarget = ColorTarget.Srgb()).width)
    println(ImageKodec.decodeAnimationFrames(d, 4, 4, applyOrientation = true, colorTarget = ColorTarget.Srgb()) { println(it.delayMillis) }.frameCount)
}';;
  loaderheic) echo 'import io.github.yuroyami.imagekodec.*
import io.github.yuroyami.imagekodec.heic.ImageKodecHeic
fun main() {
    ImageKodecHeic.install()
    val d = ByteArray(64) { it.toByte() }
    println(ImageKodec.probe(d).width)
    println(ImageKodec.decodeDownscaledTo(d, 4, 4, applyOrientation = true, colorTarget = ColorTarget.Srgb()).width)
    println(ImageKodec.decodeAnimationFrames(d, 4, 4, applyOrientation = true, colorTarget = ColorTarget.Srgb()) { println(it.delayMillis) }.frameCount)
}';;
esac; }
for probe in empty jpeg basic probe basicavif basicjxl decode loader loaderheic; do
  for t in js wasm linux jvm; do
    d=$S/size-$probe-$t; mkdir -p $d/src
    case $t in js) p="product: js/app";; wasm) p="product: wasm-js/app";; jvm) p="product: jvm/app";; linux) p=$'product:\n  type: linux/app\n  platforms: [ linuxX64 ]';; esac
    deps=""
    [ $probe != empty ] && deps=$'\ndependencies:\n  - //imagekodec\n'
    [ $probe = loaderheic ] && deps=$'\ndependencies:\n  - //imagekodec\n  - //imagekodec-heic\n'
    printf '%s\n%s\nsettings:\n  kotlin:\n    version: 2.5.0\n  jvm:\n    jdk:\n      version: 25\n    release: 11\n' "$p" "$deps" > $d/module.yaml
    body $probe > $d/src/main.kt
    grep -q "  - size-$probe-$t$" $S/project.yaml || sed -i "s/^  - bench-wasm$/  - bench-wasm\n  - size-$probe-$t/" $S/project.yaml
  done
done
