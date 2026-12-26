import io.github.yuroyami.imagekodec.*;
import io.github.yuroyami.imagekodec.heic.ImageKodecHeic;
import java.nio.file.*;
import java.util.*;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/**
 * Behaviour checks over the bench images: how many bytes a probe needs, what a cut-off file gives,
 * and how long a decode runs between two calls of its cancellation check.
 *   java -cp ... Checks probe|prefix|cancel <image dir>
 */
public final class Checks {
    static final ImageKodec K = ImageKodec.INSTANCE;
    static final ColorTarget SRC = ColorTarget.Source.INSTANCE;

    static List<Path> files(String dir) throws Exception {
        try (var s = Files.list(Path.of(dir))) { return s.filter(Files::isRegularFile).sorted().toList(); }
    }

    static boolean same(ImageInfo a, ImageInfo b) {
        return b != null && a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight() && a.getHasAlpha() == b.getHasAlpha()
            && a.isDecodable() == b.isDecodable() && a.getOrientation() == b.getOrientation();
    }

    static void probe(Path p) throws Exception {
        byte[] d = Files.readAllBytes(p);
        ImageInfo full = K.probe(d);
        // The smallest prefix from which every longer one tried gives the same size, alpha, orientation and verdict.
        int lo = 0, hi = d.length;
        while (hi - lo > 1) {
            int m = (lo + hi) >>> 1;
            if (same(full, K.probeOrNull(Arrays.copyOf(d, m)))) hi = m; else lo = m;
        }
        int frames = hi;
        if (full.getFrameCount() > 1) {
            int l = hi, h = d.length;
            while (h - l > 1) {
                int m = (l + h) >>> 1;
                ImageInfo i = K.probeOrNull(Arrays.copyOf(d, m));
                if (i != null && i.getFrameCount() == full.getFrameCount()) h = m; else l = m;
            }
            frames = h;
        }
        String err;
        try { K.probe(Arrays.copyOf(d, Math.max(1, hi - 1))); err = "gives a result (some field differs)"; } catch (Throwable t) { err = t.getClass().getSimpleName() + ": " + t.getMessage(); }
        System.out.printf(Locale.ROOT, "probe\t%s\tsize=%d\tneeds=%d\tframeCountNeeds=%d\tframes=%d\t%dx%d\tdepth=%d\talpha=%s\torientation=%s\ticc=%s\toneByteLess=%s%n",
            p.getFileName(), d.length, hi, frames, full.getFrameCount(), full.getWidth(), full.getHeight(), full.getBitDepth(), full.getHasAlpha(),
            full.getOrientation(), full.getColorProfile() != null, err);
    }

    static void prefix(Path p) throws Exception {
        byte[] d = Files.readAllBytes(p);
        StringBuilder b = new StringBuilder();
        for (int pct : new int[] { 5, 25, 50, 75, 99 }) {
            byte[] cut = Arrays.copyOf(d, (int) ((long) d.length * pct / 100));
            String r;
            try {
                KiteBitmap k = K.decode(cut, false, SRC, null);
                int[] a = k.getArgb();
                KiteBitmap whole = K.decode(d, false, SRC, null);
                int[] w = whole.getArgb();
                long eq = 0;
                if (a.length == w.length) for (int i = 0; i < a.length; i++) if (a[i] == w[i]) eq++;
                r = String.format(Locale.ROOT, "picture(%d%% of pixels final)", eq * 100 / Math.max(1, w.length));
            } catch (Throwable t) { r = t.getClass().getSimpleName() + "(" + String.valueOf(t.getMessage()).replaceAll("[\t\n]", " ") + ")"; }
            b.append("\t").append(pct).append("%: ").append(r);
        }
        System.out.println("prefix\t" + p.getFileName() + b);
    }

    /** The checks of one decode of a warmed-up JVM: how many, the longest wait between two, and the wait after the last. */
    static void cancel(Path p, int targetWidth) throws Exception {
        byte[] d = Files.readAllBytes(p);
        ImageInfo info = K.probe(d);
        if (info.getFrameCount() > 1) return;
        final int w = targetWidth == 0 ? 0 : Math.min(targetWidth, info.getWidth()), h = w == 0 ? 0 : Math.max(1, Math.round((float) info.getHeight() * w / info.getWidth()));
        long until = System.nanoTime() + 4_000_000_000L;
        final long[] last = new long[1], gap = new long[1];
        final int[] n = new int[1];
        final Function0<Unit> check = () -> { long t = System.nanoTime(); gap[0] = Math.max(gap[0], t - last[0]); last[0] = t; n[0]++; return Unit.INSTANCE; };
        double[] best = null;
        List<double[]> all = new ArrayList<>();
        while (System.nanoTime() < until || all.size() < 5) {
            n[0] = 0; gap[0] = 0; long s = last[0] = System.nanoTime();
            if (w == 0) K.decode(d, true, new ColorTarget.Srgb(), check); else K.decodeDownscaledTo(d, w, h, true, new ColorTarget.Srgb(), check);
            long e = System.nanoTime();
            all.add(new double[] { (e - s) / 1e6, gap[0] / 1e6, (e - last[0]) / 1e6, n[0] });
        }
        all.sort(Comparator.comparingDouble(a -> a[0]));
        double[] m = all.get(all.size() / 2);
        System.out.printf(Locale.ROOT, "cancel\t%s\t%s\ttotal=%.1f\tchecks=%d\tlongestGap=%.1f\tafterLast=%.1f%n", p.getFileName(), w == 0 ? "full" : "w" + w, m[0], (int) m[3], m[1], m[2]);
    }

    public static void main(String[] a) throws Exception {
        ImageKodecHeic.INSTANCE.install();
        String filter = a.length > 2 ? a[2] : ".*";
        for (Path p : files(a[1])) {
            if (!p.getFileName().toString().matches(filter)) continue;
            try {
                switch (a[0]) {
                    case "probe": probe(p); break;
                    case "prefix": prefix(p); break;
                    default: cancel(p, 0); cancel(p, 400);
                }
            } catch (Throwable t) { System.out.println(a[0] + "\t" + p.getFileName() + "\tFAILED " + t); }
        }
    }
}
