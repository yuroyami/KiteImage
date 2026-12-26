/**
 * A prototype of ImageKodec's area filter (KiteBitmap.downscaledTo) that gives the same pixels in two passes:
 * each source row is summed into the target's columns once, then added to the target row(s) it reaches.
 * It exists to measure what the filter could cost, not as a finished implementation.
 */
final class FastBox {
    static int[] scale(int[] src, int w, int h, int dw, int dh) {
        final int[] first = new int[dw], last = new int[dw], wFirst = new int[dw], wLast = new int[dw];
        for (int d = 0; d < dw; d++) {
            long s = (long) d * w, e = s + w;                       // the bin, in 1/dw of a source pixel
            int a = (int) (s / dw), b = (int) ((e - 1) / dw);
            first[d] = a; last[d] = b;
            wFirst[d] = (int) (Math.min((a + 1L) * dw, e) - s);
            wLast[d] = a == b ? 0 : (int) (e - Math.max((long) b * dw, s));
        }
        final int[] out = new int[dw * dh];
        final long[] acc = new long[4 * dw], row = new long[4 * dw];
        final int[] row3 = new int[3 * dw];
        final long area = (long) w * h, full = 255 * area;
        int dy = 0;
        boolean opaqueSoFar = true;
        for (int y = 0; y < h; y++) {
            final int base = y * w;
            int and = -1;
            for (int x = 0; x < w; x++) and &= src[base + x];
            final boolean opaque = (and >>> 24) == 255;
            if (opaque) {
                for (int d = 0, o = 0; d < dw; d++, o += 3) {
                    int r = 0, g = 0, b = 0;
                    for (int x = base + first[d] + 1, n = base + last[d]; x < n; x++) {
                        final int p = src[x];
                        r += (p >>> 16) & 0xFF; g += (p >>> 8) & 0xFF; b += p & 0xFF;
                    }
                    final int p = src[base + first[d]], q = src[base + last[d]], wf = wFirst[d], wl = wLast[d];
                    row3[o] = r * dw + ((p >>> 16) & 0xFF) * wf + ((q >>> 16) & 0xFF) * wl;
                    row3[o + 1] = g * dw + ((p >>> 8) & 0xFF) * wf + ((q >>> 8) & 0xFF) * wl;
                    row3[o + 2] = b * dw + (p & 0xFF) * wf + (q & 0xFF) * wl;
                }
            } else {
                for (int d = 0, o = 0; d < dw; d++, o += 4) {
                    long a = 0, r = 0, g = 0, b = 0;
                    for (int x = first[d], n = last[d]; x <= n; x++) {
                        final int p = src[base + x];
                        final long wa = (long) (p >>> 24) * (x == first[d] ? wFirst[d] : x == n ? wLast[d] : dw);
                        a += wa; r += ((p >>> 16) & 0xFF) * wa; g += ((p >>> 8) & 0xFF) * wa; b += (p & 0xFF) * wa;
                    }
                    row[o] = a; row[o + 1] = r; row[o + 2] = g; row[o + 3] = b;
                }
            }
            // The row covers [y * dh, (y + 1) * dh); target row dy covers [dy * h, (dy + 1) * h).
            long from = (long) y * dh, to = from + dh;
            while (from < to) {
                final long end = Math.min(to, (dy + 1L) * h), wy = end - from;
                if (opaque) {
                    final long wo = wy * 255, wa = wo * w;
                    for (int d = 0, o = 0, i = 0; d < dw; d++, o += 4, i += 3) {
                        acc[o] += wa; acc[o + 1] += row3[i] * wo; acc[o + 2] += row3[i + 1] * wo; acc[o + 3] += row3[i + 2] * wo;
                    }
                } else {
                    for (int i = 0; i < acc.length; i++) acc[i] += row[i] * wy;
                }
                if (end == (dy + 1L) * h) {
                    for (int d = 0, o = 0, at = dy * dw; d < dw; d++, o += 4) {
                        final long a = acc[o], half = a / 2;
                        out[at + d] = a == 0 ? 0 : (int) ((a + area / 2) / area) << 24 | (int) ((acc[o + 1] + half) / a) << 16
                            | (int) ((acc[o + 2] + half) / a) << 8 | (int) ((acc[o + 3] + half) / a);
                    }
                    java.util.Arrays.fill(acc, 0);
                    dy++;
                }
                from = end;
            }
        }
        return out;
    }

    /**
     * The same pixels for an opaque image, columns first: the whole rows under a target row are added up in
     * two plain int loops that HotSpot (and ART) turn into SIMD, then each target row is summed across once.
     * Null when a pixel is not opaque or more than 257 whole rows fall into one target row.
     */
    static int[] scaleOpaque(int[] src, int w, int h, int dw, int dh) {
        if (h / dh > 255) return null;
        final int[] first = new int[dw], last = new int[dw], wFirst = new int[dw], wLast = new int[dw];
        for (int d = 0; d < dw; d++) {
            long s = (long) d * w, e = s + w;
            int a = (int) (s / dw), b = (int) ((e - 1) / dw);
            first[d] = a; last[d] = b;
            wFirst[d] = (int) (Math.min((a + 1L) * dw, e) - s);
            wLast[d] = a == b ? 0 : (int) (e - Math.max((long) b * dw, s));
        }
        final int[] out = new int[dw * dh], rb = new int[w], g = new int[w], cr = new int[w], cg = new int[w], cb = new int[w];
        final long area = (long) w * h, a255 = 255 * area, half = a255 / 2;
        final double inv = 1.0 / a255;
        for (int dy = 0; dy < dh; dy++) {
            final long s = (long) dy * h, e = s + h;
            final int y0 = (int) (s / dh), y1 = (int) ((e - 1) / dh);
            final int wy0 = (int) (Math.min((y0 + 1L) * dh, e) - s), wy1 = y0 == y1 ? 0 : (int) (e - Math.max((long) y1 * dh, s));
            java.util.Arrays.fill(rb, 0); java.util.Arrays.fill(g, 0);
            int and = -1;
            for (int y = y0 + 1; y < y1; y++) and &= add(src, y * w, w, rb, g);
            and &= weigh(src, y0 * w, y1 * w, w, wy0, wy1, dh, rb, g, cr, cg, cb);
            if ((and >>> 24) != 255) return null;
            for (int d = 0, at = dy * dw; d < dw; d++) {
                final int f = first[d], l = last[d], wf = wFirst[d], wl = wLast[d];
                long r = 0, gg = 0, b = 0;
                for (int x = f + 1; x < l; x++) { r += cr[x]; gg += cg[x]; b += cb[x]; }
                r = r * dw + (long) cr[f] * wf + (long) cr[l] * wl;
                gg = gg * dw + (long) cg[f] * wf + (long) cg[l] * wl;
                b = b * dw + (long) cb[f] * wf + (long) cb[l] * wl;
                out[at + d] = 0xFF000000 | div(r * 255 + half, a255, inv) << 16 | div(gg * 255 + half, a255, inv) << 8 | div(b * 255 + half, a255, inv);
            }
        }
        return out;
    }

    /** n / d for 0 <= n < 2^52, exactly: a multiplication and a correction instead of a 64-bit division. */
    private static int div(long n, long d, double inv) {
        int q = (int) (n * inv);
        long r = n - q * d;
        return r < 0 ? q - 1 : r >= d ? q + 1 : q;
    }

    private static int add(int[] src, int at, int w, int[] rb, int[] g) {
        int and = -1;
        for (int x = 0; x < w; x++) and &= src[at + x];
        for (int x = 0; x < w; x++) rb[x] += src[at + x] & 0xFF00FF;
        for (int x = 0; x < w; x++) g[x] += (src[at + x] >>> 8) & 0xFF;
        return and;
    }

    private static int weigh(int[] src, int at0, int at1, int w, int wy0, int wy1, int dh, int[] rb, int[] g, int[] cr, int[] cg, int[] cb) {
        int and = -1;
        for (int x = 0; x < w; x++) and &= src[at0 + x] & src[at1 + x];
        for (int x = 0; x < w; x++) cr[x] = (rb[x] >>> 16) * dh + ((src[at0 + x] >>> 16) & 0xFF) * wy0 + ((src[at1 + x] >>> 16) & 0xFF) * wy1;
        for (int x = 0; x < w; x++) cg[x] = g[x] * dh + ((src[at0 + x] >>> 8) & 0xFF) * wy0 + ((src[at1 + x] >>> 8) & 0xFF) * wy1;
        for (int x = 0; x < w; x++) cb[x] = (rb[x] & 0xFFFF) * dh + (src[at0 + x] & 0xFF) * wy0 + (src[at1 + x] & 0xFF) * wy1;
        return and;
    }
}
