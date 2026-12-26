"""Prints the size table of the report as Markdown. Usage: python3 -I sizes.py <sizes.tsv>   (KB = 1,000 bytes)"""
import sys
v = {}
for line in open(sys.argv[1]):
    f = line.rstrip('\n').split('\t')
    if len(f) == 5 and f[0] == 'size': v[f[1], f[2], f[3]] = int(f[4])
cols = [('wasm', 'opt'), ('wasm', 'opt-brotli'), ('js', 'minified'), ('js', 'minified-brotli'), ('r8', 'dex'), ('r8', 'dex-gzip'), ('linux', 'stripped')]
print('| probe | ' + ' | '.join(f'{t} {w}' for t, w in cols) + ' |\n|---|' + '---|' * len(cols))
for p in ['empty', 'jpeg', 'basic', 'basicavif', 'basicjxl', 'probe', 'decode', 'loader', 'loaderheic']:
    cell = lambda k: '' if k not in v else (f'{v[k] / 1000:.1f}' if v[k] < 10000 else f'{v[k] / 1000:,.0f}')
    print(f'| {p} | ' + ' | '.join(cell((t, p, w)) for t, w in cols) + ' |')
