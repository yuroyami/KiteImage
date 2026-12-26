import io.github.yuroyami.imagekodec.*;
import io.github.yuroyami.imagekodec.heic.ImageKodecHeic;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import kotlin.Unit;
import org.jetbrains.skia.*;

/**
 * JVM decode benchmark. One library, one operation and one file per process, so that no run
 * shares a JIT profile with another.
 *
 *   java -cp ... Bench steady <lib> <op> <file> [warmMillis] [measureMillis] [minRuns]
 *   java -cp ... Bench curve  <lib> <op> <file> <runs>      every run's time from a cold process
 *   java -cp ... Bench once   <lib> <op> <file>             one decode, for the smallest heap that works
 *   java -cp ... Bench par    <lib> <op> <file> <threads>   throughput with several decodes at once
 *
 * lib: ik (ImageKodec), skia (Skiko), imageio.
 * op:  full | w400 | w400q (skia: linear mipmap filter instead of Coil's nearest) | srgb | probe
 *      | anim (all frames kept) | animstream (frames handed over one by one) | wN (N pixels wide)
 *      ik only: scaleN and fastscaleN (the area filter alone, and the prototype in FastBox.java)
 *      | toskia (the hand-off to a Skia bitmap alone) | thumb | grid4 (HEIC tiles on 4 threads)
 * -Dpreload=true loads Skia before a "curve" run starts its clock.
 */
public final class Bench {
    interface Op { Object run() throws Exception; }

    static byte[] data;
    static int srcW, srcH;
    static volatile Object sink;
    static String note = "";

    static int[] target(int w) { return new int[] { w, Math.max(1, Math.round((float) srcH * w / srcW)) }; }

    static Op ik(String op) throws Exception {
        ImageKodecHeic.INSTANCE.install();
        final ImageKodec k = ImageKodec.INSTANCE;
        final ColorTarget src = ColorTarget.Source.INSTANCE;
        switch (op) {
            case "full": return () -> k.decode(data, false, src, null);
            case "srgb": { final ColorTarget t = new ColorTarget.Srgb(); return () -> k.decode(data, true, t, null); }
            case "probe": return () -> k.probe(data);
            case "anim": return () -> k.decodeAnimation(data, false, Integer.MAX_VALUE, src, null);
            case "animstream": return () -> k.decodeAnimationFrames(data, false, Integer.MAX_VALUE, src, null, f -> { sink = f; return Unit.INSTANCE; });
            case "thumb": return () -> k.decodeThumbnail(data, Integer.MAX_VALUE, Integer.MAX_VALUE, false, src, null);
            case "grid4": {
                ExecutorService pool = Executors.newFixedThreadPool(4, r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
                k.setTileRunner(jobs -> {
                    List<Future<?>> fs = new ArrayList<>();
                    for (TileJob j : jobs) fs.add(pool.submit(j::run));
                    for (Future<?> f : fs) try { f.get(); } catch (Exception e) { throw new RuntimeException(e); }
                });
                return () -> k.decode(data, false, src, null);
            }
            case "toskia": {   // the hand-off alone: a decoded KiteBitmap to a Skia bitmap, as imagekodec-compose does it
                final KiteBitmap b = k.decode(data, false, src, null);
                return () -> {
                    Bitmap s = io.github.yuroyami.kitecanvas.pixels.skia.SkiaBitmaps.toSkiaBitmap(
                        io.github.yuroyami.kitecanvas.pixels.PixelBuffer.Companion.ofInts(b.getArgb(), b.getWidth(), b.getHeight(), io.github.yuroyami.kitecanvas.pixels.AlphaKind.Straight));
                    int[] r = { s.getWidth(), s.getHeight() };
                    s.close();
                    return r;
                };
            }
            default: {
                final int[] t = target(Integer.parseInt(op.replaceAll("[^0-9]", "")));
                if (op.startsWith("scale") || op.startsWith("fastscale")) {   // the area filter alone, on a decoded bitmap
                    final KiteBitmap b = k.decode(data, false, src, null);
                    final int[] px = b.getArgb();
                    final int bw = b.getWidth(), bh = b.getHeight();
                    if (op.startsWith("fastscaleV")) {
                        System.err.println("fastscaleV gives the same pixels: " + Arrays.equals(FastBox.scaleOpaque(px, bw, bh, t[0], t[1]), ScalingKt.downscaledTo(b, t[0], t[1]).getArgb()));
                        return () -> { FastBox.scaleOpaque(px, bw, bh, t[0], t[1]); return t; };
                    }
                    if (op.startsWith("fast")) {
                        boolean same = Arrays.equals(FastBox.scale(px, bw, bh, t[0], t[1]), ScalingKt.downscaledTo(b, t[0], t[1]).getArgb());
                        System.err.println("fastscale gives the same pixels: " + same);
                        return () -> { FastBox.scale(px, bw, bh, t[0], t[1]); return t; };
                    }
                    return () -> ScalingKt.downscaledTo(b, t[0], t[1]);
                }
                return () -> k.decodeDownscaledTo(data, t[0], t[1], false, src, null);
            }
        }
    }

    static Op skia(String op) {
        switch (op) {
            case "full": return () -> {
                try (Data d = Data.Companion.makeFromBytes(data, 0, data.length); Codec c = Codec.Companion.makeFromData(d)) {
                    Bitmap b = new Bitmap();
                    b.allocPixels(new org.jetbrains.skia.ImageInfo(c.getWidth(), c.getHeight(), ColorType.Companion.getN32(), ColorAlphaType.PREMUL, null));
                    c.readPixels(b);
                    int[] r = { b.getWidth(), b.getHeight() };
                    b.close();
                    return r;
                }
            };
            case "probe": return () -> {
                try (Data d = Data.Companion.makeFromBytes(data, 0, data.length); Codec c = Codec.Companion.makeFromData(d)) {
                    return new int[] { c.getWidth(), c.getHeight() };
                }
            };
            case "anim": case "animstream": return () -> {
                try (Data d = Data.Companion.makeFromBytes(data, 0, data.length); Codec c = Codec.Companion.makeFromData(d)) {
                    Bitmap b = new Bitmap();
                    b.allocPixels(new org.jetbrains.skia.ImageInfo(c.getWidth(), c.getHeight(), ColorType.Companion.getN32(), ColorAlphaType.PREMUL, null));
                    int n = c.getFrameCount();
                    for (int i = 0; i < n; i++) { if (i == 0) c.readPixels(b, 0); else c.readPixels(b, i, i - 1); }
                    int[] r = { b.getWidth(), b.getHeight(), n };
                    b.close();
                    return r;
                }
            };
            default: {
                // What Coil does off Android: a lazy image drawn into a bitmap of the target size.
                final boolean quality = op.endsWith("q");
                final int[] t = target(Integer.parseInt(op.replaceAll("[^0-9]", "")));
                final SamplingMode mode = quality ? new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR) : SamplingMode.Companion.getDEFAULT();
                return () -> {
                    try (Image img = Image.Companion.makeFromEncoded(data)) {
                        Bitmap b = new Bitmap();
                        b.allocN32Pixels(t[0], t[1], false);
                        try (Canvas c = new Canvas(b, new SurfaceProps())) {
                            c.drawImageRect(img, org.jetbrains.skia.Rect.Companion.makeWH(img.getWidth(), img.getHeight()),
                                org.jetbrains.skia.Rect.Companion.makeWH(t[0], t[1]), mode, null, false);
                        }
                        int[] r = { b.getWidth(), b.getHeight(), b.getColor(t[0] / 2, t[1] / 2) };
                        b.close();
                        return r;
                    }
                };
            }
        }
    }

    static Op imageio(String op) {
        ImageIO.setUseCache(false);
        switch (op) {
            case "full": return () -> ImageIO.read(new ByteArrayInputStream(data));
            case "probe": return () -> {
                try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
                    ImageReader r = ImageIO.getImageReaders(in).next();
                    r.setInput(in);
                    int[] v = { r.getWidth(0), r.getHeight(0) };
                    r.dispose();
                    return v;
                }
            };
            case "anim": case "animstream": return () -> {
                try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
                    ImageReader r = ImageIO.getImageReaders(in).next();
                    r.setInput(in);
                    int n = r.getNumImages(true);
                    BufferedImage last = null;
                    for (int i = 0; i < n; i++) last = r.read(i);   // raw frames: ImageIO does not composite
                    r.dispose();
                    return last;
                }
            };
            default: {
                final int[] t = target(Integer.parseInt(op.replaceAll("[^0-9]", "")));
                return () -> {
                    try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
                        ImageReader r = ImageIO.getImageReaders(in).next();
                        r.setInput(in);
                        ImageReadParam p = r.getDefaultReadParam();
                        int s = Math.max(1, Math.min(r.getWidth(0) / t[0], r.getHeight(0) / t[1]));
                        p.setSourceSubsampling(s, s, 0, 0);
                        BufferedImage i = r.read(0, p);
                        r.dispose();
                        return i;
                    }
                };
            }
        }
    }

    static Op make(String lib, String op) throws Exception {
        switch (lib) { case "ik": return ik(op); case "skia": return skia(op); case "imageio": return imageio(op); default: throw new IllegalArgumentException(lib); }
    }

    static String size(Object o) {
        if (o instanceof KiteBitmap b) return b.getWidth() + "x" + b.getHeight();
        if (o instanceof KiteAnimation a) return a.getWidth() + "x" + a.getHeight() + "*" + a.getFrames().size();
        if (o instanceof KiteAnimationTiming a) return a.getWidth() + "x" + a.getHeight() + "*" + a.getFrameCount();
        if (o instanceof io.github.yuroyami.imagekodec.ImageInfo i) return i.getWidth() + "x" + i.getHeight();
        if (o instanceof BufferedImage b) return b.getWidth() + "x" + b.getHeight();
        if (o instanceof int[] a) return a[0] + "x" + a[1];
        return String.valueOf(o);
    }

    static double ms(long ns) { return ns / 1e6; }

    public static void main(String[] a) throws Exception {
        String mode = a[0], lib = a[1], op = a[2];
        data = Files.readAllBytes(java.nio.file.Path.of(a[3]));
        String name = java.nio.file.Path.of(a[3]).getFileName().toString();
        // Dimensions from a side table, so that no decoder is touched before the clock starts.
        String dims = System.getProperty("dims");
        if (dims != null) { String[] d = dims.split("x"); srcW = Integer.parseInt(d[0]); srcH = Integer.parseInt(d[1]); }

        if (mode.equals("once")) { sink = make(lib, op).run(); System.out.println("ok " + size(sink)); return; }

        if (mode.equals("curve")) {
            int n = Integer.parseInt(a[4]);
            double[] t = new double[n];
            long c0 = ManagementFactory.getRuntimeMXBean().getStartTime();
            // A Compose app has already loaded Skia to draw its first frame.
            if (Boolean.getBoolean("preload") && lib.equals("skia")) { Bitmap b = new Bitmap(); b.allocN32Pixels(4, 4, true); b.close(); }
            for (int i = 0; i < n; i++) {
                long s = System.nanoTime();
                sink = (i == 0 ? (cur = make(lib, op)) : cur).run();     // the first run includes class loading and native library loading
                t[i] = ms(System.nanoTime() - s);
                if (i == 0) note = "sinceJvmStart=" + (System.currentTimeMillis() - c0);
            }
            StringBuilder b = new StringBuilder();
            for (double v : t) b.append(String.format(Locale.ROOT, "%.1f,", v));
            System.out.println("curve\t" + lib + "\t" + op + "\t" + name + "\t" + note + "\t" + b);
            return;
        }

        if (mode.equals("par")) {
            int threads = Integer.parseInt(a[4]);
            Op o = make(lib, op);
            long end = System.nanoTime() + 6_000_000_000L;
            while (System.nanoTime() < end) sink = o.run();
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            long s = System.nanoTime();
            final long stop = s + 6_000_000_000L;
            List<Future<Integer>> fs = new ArrayList<>();
            for (int i = 0; i < threads; i++) fs.add(pool.submit(() -> { int c = 0; Object keep = null; while (System.nanoTime() < stop) { keep = o.run(); c++; } sink = keep; return c; }));
            int total = 0;
            for (Future<Integer> f : fs) total += f.get();
            double secs = (System.nanoTime() - s) / 1e9;
            System.out.printf(Locale.ROOT, "par\t%s\t%s\t%s\tthreads=%d\t%.2f decodes/s%n", lib, op, name, threads, total / secs);
            pool.shutdown();
            return;
        }

        long warm = a.length > 4 ? Long.parseLong(a[4]) : 4000, measure = a.length > 5 ? Long.parseLong(a[5]) : 4000;
        int minRuns = a.length > 6 ? Integer.parseInt(a[6]) : 11;
        Op o = make(lib, op);
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long until = System.nanoTime() + warm * 1_000_000;
        int warmRuns = 0;
        while (System.nanoTime() < until || warmRuns < 5) { sink = o.run(); warmRuns++; }
        // A probe takes microseconds, so it runs in batches.
        int batch = op.equals("probe") ? 200 : 1;
        List<Double> t = new ArrayList<>();
        long allocated = 0;
        until = System.nanoTime() + measure * 1_000_000;
        long id = Thread.currentThread().getId();
        while (System.nanoTime() < until || t.size() < minRuns) {
            long al = bean.getThreadAllocatedBytes(id);
            long s = System.nanoTime();
            for (int i = 0; i < batch; i++) sink = o.run();
            long e = System.nanoTime();
            allocated = bean.getThreadAllocatedBytes(id) - al;
            t.add(ms(e - s) / batch);
        }
        Collections.sort(t);
        int n = t.size();
        System.out.printf(Locale.ROOT, "steady\t%s\t%s\t%s\t%s\tn=%d\tmed=%.4f\tp10=%.4f\tp90=%.4f\tmin=%.4f\tmax=%.4f\talloc=%d%n",
            lib, op, name, size(sink), n, t.get(n / 2), t.get(n / 10), t.get(Math.min(n - 1, n * 9 / 10)), t.get(0), t.get(n - 1), allocated / batch);
    }

    static Op cur;
}
