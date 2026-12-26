// Usage: node fastbox-bench.mjs <kotlin-output dir of bench-js> <image dir>
import { readFileSync } from 'node:fs'
import { scaleOpaque } from './fastbox.mjs'
const m = await import(process.argv[2] + '/bench-js.mjs')
const med = (f, n) => { const t = []; for (let i = 0; i < n; i++) { const s = performance.now(); f(); t.push(performance.now() - s) } return t.sort((a, b) => a - b)[n >> 1].toFixed(1) }
for (const [f, w, h, dw, dh] of [['screen-phone.png', 1080, 2400, 400, 889], ['fjord-1080.png', 1080, 1350, 400, 500], ['fjord12-lossy.webp', 4000, 3000, 400, 300]]) {
  const data = new Int8Array(readFileSync(process.argv[3] + '/' + f))
  const full = m.webDecode('full', data, w, h), small = m.webDecode('w' + dw, data, w, h)
  const argb = new Int32Array(w * h), px = full.rgba
  for (let i = 0; i < argb.length; i++) argb[i] = px[4 * i + 3] << 24 | px[4 * i] << 16 | px[4 * i + 1] << 8 | px[4 * i + 2]
  const out = scaleOpaque(argb, w, h, dw, dh)
  let same = true; for (let i = 0; i < out.length; i++) { const q = small.rgba; if (out[i] !== (q[4 * i + 3] << 24 | q[4 * i] << 16 | q[4 * i + 1] << 8 | q[4 * i + 2])) { same = false; break } }
  console.log(`jsfilter\t${f}\t${dw}x${dh}\tdecode=${full.decodeMs.toFixed(1)}\tdecodeAndFilter=${small.decodeMs.toFixed(1)}\tprototypeFilter=${med(() => scaleOpaque(argb, w, h, dw, dh), 25)}\tsamePixels=${same}`)
}
