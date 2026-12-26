#!/usr/bin/env python3
"""One row per case, one column per runtime, with ratios. Usage: cross.py <results dir>"""
import re, sys, os
from collections import OrderedDict
R=sys.argv[1]
def best(d, key, med, extra=None):
    if key not in d or med < d[key][0]: d[key]=(med, extra)
J=OrderedDict()
for f in ('jvm-steady.tsv','jvm-steady-round2.tsv','jvm-extra.tsv'):
    for l in open(os.path.join(R,f)):
        c=l.rstrip('\n').split('\t')
        if c[0]!='steady' or c[1] not in ('ik','skia'): continue
        m=re.search(r'med=([\d.]+)',l)
        if m: best(J.setdefault(c[1],OrderedDict()),(c[3],c[2]),float(m.group(1)))
cols=OrderedDict()
def add(name, path, filt):
    p=os.path.join(R,path)
    if not os.path.exists(p): return
    d=cols.setdefault(name,OrderedDict())
    for l in open(p):
        c=l.rstrip('\n').split('\t')
        if c[0]!='steady' or not filt(c): continue
        m=re.search(r'med=([\d.]+)',l)
        if m: best(d,(c[3],c[2]),float(m.group(1)))
add('K/N linuxX64','linux-steady.tsv',lambda c:c[1]=='linux')
add('ART jit','art.tsv',lambda c:c[1].split()[-1]=='jit')
add('ART aot','art.tsv',lambda c:c[1].split()[-1]=='aot')
add('node js','node-steady.tsv',lambda c:c[1]=='node-js')
add('node wasm','node-steady.tsv',lambda c:c[1]=='node-wasm')
add('chrome js','web.tsv',lambda c:c[1]=='js-chrome')
add('chrome js','web-fresh.tsv',lambda c:c[1]=='js-chrome')
add('chrome wasm','web.tsv',lambda c:c[1]=='wasm-chrome')
add('chrome wasm','web-fresh.tsv',lambda c:c[1]=='wasm-chrome')
add('chrome native','web.tsv',lambda c:c[1]=='native')
add('chrome native','web-fresh.tsv',lambda c:c[1]=='native')
keys=OrderedDict()
for d in cols.values():
    for k in d: keys[k]=1
names=[n for n in cols if cols[n]]
print('| Image | Op | JVM | '+' | '.join(f'{n} | ×' for n in names)+' |')
print('|---|---|---|'+'---|---|'*len(names))
for k in keys:
    j=J['ik'].get(k,(None,))[0]
    row=[k[0],k[1],f'{j:.1f}' if j else '']
    for n in names:
        v=cols[n].get(k,(None,))[0]
        row+= [f'{v:.1f}' if v else '', f'{v/j:.2f}' if v and j else '']
    print('| '+' | '.join(row)+' |')
