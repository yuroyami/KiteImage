#!/bin/bash
# What the size probes weigh on Android after R8. Usage: r8.sh <bench dir> <out.tsv> ["probe probe ..."]
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
B=$1; OUT=$2; J=$B/harness/jars; W=$B/size-work/r8; mkdir -p $W; JH=$(dirname $(dirname $(readlink -f $(which java))))
# The classes that the last `measure.sh ... jvm` compiled. The jar of the library is older and lacks BenchSizeProbes.
CORE=$B/size-work/imagekodec-jvm-probes.jar; rm -f $CORE; jar --create --file $CORE -C $B/imagekodec-src/build/artifacts/CompiledJvmArtifact/imagekodecjvm/kotlin-output .
unzip -l $CORE | grep -q BenchSizeProbes || { echo "no BenchSizeProbes in $CORE, run measure.sh ... jvm first"; exit 1; }
printf -- '-keep class MainKt { public static void main(java.lang.String[]); }\n-keep class MainKt { public static void main(); }\n-dontwarn **\n-allowaccessmodification\n' > $W/keep.pro
for p in ${3:-empty jpeg basic decode loader loaderheic}; do
  main=$(ls $B/imagekodec-src/build/tasks/_size-$p-jvm_jarJvm*/*.jar | head -1); rm -rf $W/$p; mkdir -p $W/$p
  java -Xmx3g -cp $B/downloads/r8/r8.jar com.android.tools.r8.R8 --release --min-api 26 --lib $JH --pg-conf $W/keep.pro --output $W/$p $main $CORE $J/imagekodec-heic-jvm.jar $J/kotlin-stdlib-2.5.0.jar $J/archivekodec-jvm-0.2.0.jar 2>&1 | grep -v "^Info\|^Warning" | head -5
  d=$(cat $W/$p/*.dex | wc -c); z=$(cat $W/$p/*.dex | gzip -9 | wc -c); r=$(find $W/$p -type f ! -name '*.dex' -printf '%s\n' | awk '{s+=$1} END {print s+0}')
  printf 'size\tr8\t%s\tdex\t%s\nsize\tr8\t%s\tdex-gzip\t%s\nsize\tr8\t%s\tother-files\t%s\n' $p $d $p $z $p $r >> $OUT
done
