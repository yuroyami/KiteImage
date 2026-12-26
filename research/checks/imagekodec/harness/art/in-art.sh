#!/bin/bash
# Runs a command inside the ART root, in its own mount namespace. Usage: in-art.sh <root> <command> [args]
R=$1; shift
exec unshare -m bash -c 'R=$1; shift; mount --make-rprivate /; mount -t proc proc $R/proc
exec env -i PATH=/apex/com.android.art/bin:/apex/com.android.runtime/bin HOME=/data TMPDIR=/data/local/tmp ANDROID_ROOT=/system ANDROID_DATA=/data \
  ANDROID_ART_ROOT=/apex/com.android.art ANDROID_I18N_ROOT=/apex/com.android.i18n ANDROID_TZDATA_ROOT=/apex/com.android.tzdata \
  /usr/sbin/chroot $R "$@"' _ "$R" "$@"
