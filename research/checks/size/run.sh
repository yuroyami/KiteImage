#!/bin/bash
# What Coil 3.7.0 weighs in an Android app after R8: an app that calls one AsyncImage, with the OkHttp binding.
# Usage: [MAVEN=<mirror>] run.sh <r8.jar> <work dir>. Compose, OkHttp, Okio, coroutines and the standard library are on the classpath and not counted.
set -eu
R8=$1; W=$2; M=${MAVEN:-https://repo1.maven.org/maven2}; mkdir -p "$W/in" "$W/cp" "$W/out"; cd "$W"
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS || true
for a in coil-android coil-compose-android coil-compose-core-android coil-core-android coil-network-core-android coil-network-okhttp-android; do
  curl -sSf -o $a.aar $M/io/coil-kt/coil3/$a/3.7.0/$a-3.7.0.aar; unzip -p $a.aar classes.jar > in/$a.jar
done
lib() { curl -sSf -o cp/$1.jar $M/$2; }
lib stdlib org/jetbrains/kotlin/kotlin-stdlib/2.4.21/kotlin-stdlib-2.4.21.jar
lib coroutines org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.11.0/kotlinx-coroutines-core-jvm-1.11.0.jar
lib okio com/squareup/okio/okio-jvm/3.16.4/okio-jvm-3.16.4.jar
lib okhttp com/squareup/okhttp3/okhttp-jvm/5.3.2/okhttp-jvm-5.3.2.jar
for m in runtime/runtime foundation/foundation ui/ui ui/ui-graphics ui/ui-unit ui/ui-geometry; do
  n=${m#*/}; lib $n org/jetbrains/compose/$m-desktop/1.13.0/$n-desktop-1.13.0.jar
done
cat > keep.pro <<'P'
-keep class coil3.compose.SingletonAsyncImageKt { *** AsyncImage-10Xjiaw(...); }
-keep class * implements coil3.util.FetcherServiceLoaderTarget { <init>(...); }
-keep class * extends coil3.target.GenericViewTarget { *; }
-dontwarn **
-allowaccessmodification
-ignorewarnings
P
C=""; for j in cp/*.jar; do C="$C --classpath $j"; done
java -Xmx3g -cp "$R8" com.android.tools.r8.R8 --release --min-api 26 --lib "$(dirname "$(dirname "$(readlink -f "$(which java)")")")" $C --pg-conf keep.pro --output out in/*.jar 2>&1 | grep -v '^Info\|^Warning' || true
echo "dex $(stat -c %s out/classes.dex) bytes, gzip $(gzip -9 -c out/classes.dex | wc -c) bytes"
