// The area filter without 64-bit integers, as Kotlin/JS code could be written: Int32Array sums and doubles, which are exact
// up to 2^53. Gives the same pixels as KiteBitmap.downscaledTo for opaque images. Usage: node fastbox.mjs <bench-js.mjs dir>
export function scaleOpaque(src, w, h, dw, dh) {
  const first = new Int32Array(dw), last = new Int32Array(dw), wf = new Int32Array(dw), wl = new Int32Array(dw)
  for (let d = 0; d < dw; d++) {
    const s = d * w, e = s + w, a = Math.floor(s / dw), b = Math.floor((e - 1) / dw)
    first[d] = a; last[d] = b; wf[d] = Math.min((a + 1) * dw, e) - s; wl[d] = a === b ? 0 : e - Math.max(b * dw, s)
  }
  const out = new Int32Array(dw * dh), rb = new Int32Array(w), g = new Int32Array(w), cr = new Int32Array(w), cg = new Int32Array(w), cb = new Int32Array(w)
  const a255 = 255 * w * h, half = Math.floor(a255 / 2)
  for (let dy = 0; dy < dh; dy++) {
    const s = dy * h, e = s + h, y0 = Math.floor(s / dh), y1 = Math.floor((e - 1) / dh)
    const wy0 = Math.min((y0 + 1) * dh, e) - s, wy1 = y0 === y1 ? 0 : e - Math.max(y1 * dh, s)
    rb.fill(0); g.fill(0)
    let and = -1
    for (let y = y0 + 1; y < y1; y++) {
      const at = y * w | 0
      for (let x = 0; x < w; x++) { const p = src[at + x | 0]; and &= p; rb[x] = rb[x] + (p & 0xFF00FF) | 0; g[x] = g[x] + (p >>> 8 & 0xFF) | 0 }
    }
    const a0 = y0 * w | 0, a1 = y1 * w | 0
    for (let x = 0; x < w; x++) {
      const p = src[a0 + x | 0], q = src[a1 + x | 0]; and &= p & q
      cr[x] = Math.imul(rb[x] >>> 16, dh) + Math.imul(p >>> 16 & 0xFF, wy0) + Math.imul(q >>> 16 & 0xFF, wy1) | 0
      cg[x] = Math.imul(g[x], dh) + Math.imul(p >>> 8 & 0xFF, wy0) + Math.imul(q >>> 8 & 0xFF, wy1) | 0
      cb[x] = Math.imul(rb[x] & 0xFFFF, dh) + Math.imul(p & 0xFF, wy0) + Math.imul(q & 0xFF, wy1) | 0
    }
    if (and >>> 24 !== 255) return null
    const at = dy * dw | 0
    for (let d = 0; d < dw; d++) {
      const f = first[d], l = last[d], u = wf[d], v = wl[d]
      let r = 0, gg = 0, b = 0
      for (let x = f + 1 | 0; x < l; x++) { r += cr[x]; gg += cg[x]; b += cb[x] }
      r = (r * dw + cr[f] * u + cr[l] * v) * 255 + half; gg = (gg * dw + cg[f] * u + cg[l] * v) * 255 + half; b = (b * dw + cb[f] * u + cb[l] * v) * 255 + half
      out[at + d | 0] = 0xFF000000 | Math.floor(r / a255) << 16 | Math.floor(gg / a255) << 8 | Math.floor(b / a255)
    }
  }
  return out
}
