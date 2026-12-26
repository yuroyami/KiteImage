"""Merges steady-state rounds: for every (lib, op, file) the lowest median over the rounds, with its p10, p90 and allocation.
Usage: python3 -I table.py <tsv>... ; a round is one file. Prints the rows and marks a round whose p10 is 15 % under its median."""
import sys, collections
rows = collections.OrderedDict()
for path in sys.argv[1:]:
    for line in open(path):
        if not line.startswith('steady\t'): continue
        f = line.rstrip('\n').split('\t')
        kv = dict(x.split('=', 1) for x in f[5:] if '=' in x)
        r = dict(size=f[4], n=int(kv['n']), med=float(kv['med']), p10=float(kv['p10']), p90=float(kv['p90']), mn=float(kv['min']), alloc=int(kv.get('alloc', 0)))
        rows.setdefault((f[3], f[2], f[1]), []).append(r)
for (file, op, lib), rs in rows.items():
    b = min(rs, key=lambda r: r['med'])
    noisy = 'NOISY' if b['p10'] < 0.87 * b['med'] or b['p90'] > 1.2 * b['med'] else ''
    print(f"{file:32s} {op:10s} {lib:8s} {b['size']:14s} med={b['med']:9.2f} p10={b['p10']:9.2f} p90={b['p90']:9.2f} min={b['mn']:9.2f} alloc={b['alloc']/1e6:8.2f}MB rounds={len(rs)} meds={','.join('%.1f' % r['med'] for r in rs)} {noisy}")
