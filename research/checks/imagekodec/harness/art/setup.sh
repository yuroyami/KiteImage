#!/bin/bash
# Unpacks the modules into a chroot. Usage: setup.sh <dir of fetch.sh> <chroot>. Then: build.sh, dex2oat.sh, run-art-all.sh.
set -e
D=$1; C=$2
mkdir -p $C/{apex,system/{bin,lib64,etc,framework},data/{local/tmp,dalvik-cache/x86_64},dev,proc,linkerconfig,tmp}
for m in art runtime i18n tzdata conscrypt; do
  n=com.android.$m; [ -d $C/apex/$n/etc ] || [ -d $C/apex/$n/lib64 ] && continue
  t=$(mktemp -d -p $D); unzip -q -o $D/apex/$n.apex apex_payload.img -d $t; mkdir -p $C/apex/$n
  debugfs -R "rdump / $C/apex/$n" $t/apex_payload.img 2>/dev/null; rm -r $t
done
cp -n $D/syslib/*.so $C/system/lib64/ 2>/dev/null || true
ln -sf /apex/com.android.runtime/bin/linker64 $C/system/bin/linker64
for l in libc libm libdl libdl_android; do ln -sf /apex/com.android.runtime/lib64/bionic/$l.so $C/system/lib64/$l.so; done
echo liblog.so > $C/system/etc/public.libraries.txt
# Three system libraries that ART only links against: empty stand-ins, over the prebuilts that would need more of the system.
H=$(dirname $(readlink -f $0))
stub() { gcc -shared -fPIC -nostdlib -Wl,-soname,$2 -Wl,--hash-style=both -o $C/system/lib64/$2 $H/stub/$1.c; }
stub statssocket libstatssocket.so; stub heapprofd heapprofd_client_api.so; stub palette libartpalette-system.so
cp $H/ld.config.txt $C/linkerconfig/ld.config.txt
[ -e $C/dev/null ] || { mknod -m 666 $C/dev/null c 1 3; mknod -m 666 $C/dev/zero c 1 5; mknod -m 666 $C/dev/urandom c 1 9; mknod -m 666 $C/dev/random c 1 8; }
ls $C/apex/com.android.art/bin $C/apex/com.android.art/javalib $C/system/lib64
