#!/bin/bash
# Compiles the benchmark jar ahead of time. Usage: dex2oat.sh <bench dir> <mode dir name> <compiler filter>
B=$1; M=$2; F=$3; R=$B/art-root; J=/apex/com.android.art/javalib
BCP=$J/core-oj.jar:$J/core-libart.jar:$J/okhttp.jar:$J/bouncycastle.jar:$J/apache-xml.jar:/apex/com.android.i18n/javalib/core-icu4j.jar
mkdir -p $R/data/bench/$M/oat/x86_64; cp ${SRC:-$R/data/bench/bench.jar} $R/data/bench/$M/bench.jar
time $B/harness/art/in-art.sh $R /apex/com.android.art/bin/dex2oat64 --runtime-arg -Xbootclasspath:$BCP --runtime-arg -Xbootclasspath-locations:$BCP \
  --boot-image=$J/boot.art --instruction-set=x86_64 --instruction-set-variant=silvermont --compiler-filter=$F --class-loader-context=PCL[] \
  --dex-file=/data/bench/$M/bench.jar --dex-location=/data/bench/$M/bench.jar --oat-file=/data/bench/$M/oat/x86_64/bench.odex -j4 2>&1 | grep -v ld.config
ls -la $R/data/bench/$M/oat/x86_64
