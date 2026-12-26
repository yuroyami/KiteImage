#!/bin/bash
# Compiles ArtBench and turns it and the libraries into one dex jar. Usage: build.sh <bench dir> <jar dir> <out.jar>
set -e
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
B=$1; J=$2; OUT=$3; W=$(mktemp -d -p $B); trap "rm -r $W" EXIT; mkdir $W/c $W/d
JH=$(dirname $(dirname $(readlink -f $(which java))))
CP=$(ls $J/imagekodec-jvm.jar $J/imagekodec-heic-jvm.jar $J/kotlin-stdlib-2.5.0.jar $J/archivekodec-jvm-0.2.0.jar)
javac --release 11 -cp "$(echo $CP | tr ' ' ':')" -d $W/c $B/harness/art/ArtBench.java
java -Xmx3g -cp $B/downloads/r8/r8.jar com.android.tools.r8.D8 --release --min-api 31 --lib $JH --output $W/d $CP $W/c/*.class
mkdir -p $(dirname $OUT); rm -f $OUT; (cd $W/d && zip -q -0 $OUT *.dex); ls -la $OUT
