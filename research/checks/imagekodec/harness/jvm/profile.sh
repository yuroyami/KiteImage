#!/bin/bash
# Where a decode spends its time: a JFR recording of the warmed-up loop, added up by the method that runs.
# Usage: profile.sh <bench dir> <out.txt> <op:file:WxH>...
B=$1; OUT=$2; shift 2; unset _JAVA_OPTIONS JAVA_TOOL_OPTIONS
CP="$B/harness/jvm/classes:$(ls $B/harness/jars/*.jar | tr '\n' ':')"; T=$(mktemp -d -p $B/logs)
for c in "$@"; do IFS=: read -r op f d <<< "$c"
  java -Xms2g -Xmx2g -XX:+UnlockDiagnosticVMOptions -XX:+DebugNonSafepoints -XX:StartFlightRecording=filename=$T/r.jfr,settings=profile,delay=4s -Xlog:jfr*=off -Ddims=$d -cp "$CP" Bench steady ik $op $B/images/$f 4500 8000 > $T/line 2>/dev/null
  { echo "== $op $f"; cat $T/line; jfr print --events jdk.ExecutionSample --stack-depth 1 $T/r.jfr | grep -A1 "stackTrace = \[" | grep "line:" | sed 's/^ *//; s/line:.*//; s/(.*//' | sort | uniq -c | sort -rn | awk '{n[NR]=$1; m[NR]=$2; t+=$1} END {for (i=1;i<=NR && i<=20;i++) printf "%5.1f%%  %s\n", 100*n[i]/t, m[i]}'; } >> $OUT
done; rm -r $T
