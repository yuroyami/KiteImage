#!/bin/bash
# Compiles every native and web target of every published module, one task at a time. The toolchain starts one 3 GB
# compiler for each native task with no limit, so a single build of all targets needs more memory than a CI machine has.
# `./kotlin check klibAbi` reads the klibs that this leaves behind. With --list, it only prints the tasks.
set -euo pipefail
cd "$(dirname "$0")/.."
modules=$(grep -l '//library.module-template.yaml' */module.yaml | xargs grep -l 'type: kmp/lib' | xargs -n1 dirname | paste -sd'|' -)
tasks=$(./kotlin show tasks | sed -nE "s/^task (:($modules):compile([A-Za-z0-9]+Release|Js|WasmJs|WasmWasi))( .*)?$/\1/p" | grep -vE 'Test|AndroidRelease$')
test -n "$tasks"
if [ "${1:-}" = "--list" ]; then echo "$tasks"; exit; fi
for task in $tasks; do
  echo "::group::$task"
  ./kotlin task "$task"
  echo "::endgroup::"
done
