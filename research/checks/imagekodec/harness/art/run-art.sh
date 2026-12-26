#!/bin/bash
# One run of ArtBench on Android's own runtime. Usage: run-art.sh <bench dir> <jit|int|aot|aotjit> <ArtBench args>
B=$1; MODE=$2; shift 2; R=$B/art-root; J=/apex/com.android.art/javalib
BCP=$J/core-oj.jar:$J/core-libart.jar:$J/okhttp.jar:$J/bouncycastle.jar:$J/apache-xml.jar:/apex/com.android.i18n/javalib/core-icu4j.jar
HEAP="-Xms${HEAPSTART:-16m} -Xmx${HEAPMAX:-512m}"
case $MODE in
  jit|fastjit|fast2jit) O="-Xusejit:true -Xjitinitialsize:64k";; int|fastint) O="-Xusejit:false -Xint";; aot|fastaot) O="-Xusejit:false";; aotjit) O="-Xusejit:true";;
esac
JAR=/data/bench/$MODE/bench.jar; [ -f $R$JAR ] || JAR=/data/bench/bench.jar
exec $B/harness/art/in-art.sh $R /apex/com.android.art/bin/dalvikvm64 -Xbootclasspath:$BCP -Xbootclasspath-locations:$BCP -Ximage:$J/boot.art $O $HEAP -Dtag=$MODE -cp $JAR ArtBench "$@"
