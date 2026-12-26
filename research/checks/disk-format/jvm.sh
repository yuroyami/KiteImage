#!/bin/bash
# Decode times of the small copies with Skia and with ImageKodec on the JVM. Usage: jvm.sh <bench dir> <files>
B=$1; F=$2; CP=$(ls $B/harness/jars/*.jar | tr '\n' ':')$B/harness/jvm/classes
for f in $F/*; do for lib in skia ik; do
  java -Xms1g -Xmx1g -cp "$CP" Bench steady $lib full $f 2500 1500 2>/dev/null | cut -f2,4,5,7
done; done
