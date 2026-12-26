import io.github.yuroyami.imagekodec.*;
import io.github.yuroyami.imagekodec.heic.ImageKodecHeic;
import java.io.*;
import java.util.*;
import kotlin.Unit;

/**
 * The ImageKodec part of harness/jvm/Bench.java without any class that Android lacks, for dalvikvm (and HotSpot).
 *   ArtBench curve  <op> <file> <width> <height> <runs>                 every decode from the first one of the process
 *   ArtBench steady <op> <file> <width> <height> <warmMillis> <measureMillis> <minRuns>
 */
public final class ArtBench {
    interface Op { Object run() throws Exception; }
    static volatile Object sink;

    static byte[] read(String path) throws IOException {
        File f = new File(path);
        byte[] d = new byte[(int) f.length()];
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) { in.readFully(d); }
        return d;
    }

    static Op make(String op, final byte[] data, int w, int h) {
        ImageKodecHeic.INSTANCE.install();
        final ImageKodec k = ImageKodec.INSTANCE;
        final ColorTarget src = ColorTarget.Source.INSTANCE;
        if (op.equals("full")) return () -> k.decode(data, false, src, null);
        if (op.equals("probe")) return () -> k.probe(data);
        if (op.equals("animstream")) return () -> k.decodeAnimationFrames(data, false, Integer.MAX_VALUE, src, null, f -> { sink = f; return Unit.INSTANCE; });
        final int tw = Integer.parseInt(op.substring(1)), th = Math.max(1, Math.round((float) h * tw / w));
        return () -> k.decodeDownscaledTo(data, tw, th, false, src, null);
    }

    public static void main(String[] a) throws Exception {
        String op = a[1];
        byte[] data = read(a[2]);
        String name = new File(a[2]).getName();
        int w = Integer.parseInt(a[3]), h = Integer.parseInt(a[4]);
        String vm = System.getProperty("java.vm.name") + " " + System.getProperty("java.vm.version") + " " + System.getProperty("tag", "");
        if (a[0].equals("curve")) {
            int n = Integer.parseInt(a[5]);
            StringBuilder b = new StringBuilder();
            Op o = null;
            for (int i = 0; i < n; i++) {
                long s = System.nanoTime();
                if (o == null) o = make(op, data, w, h);
                sink = o.run();
                b.append(String.format(Locale.ROOT, "%.1f,", (System.nanoTime() - s) / 1e6));
            }
            System.out.println("curve\t" + vm + "\t" + op + "\t" + name + "\t" + b);
            return;
        }
        long warm = Long.parseLong(a[5]), measure = Long.parseLong(a[6]);
        int min = Integer.parseInt(a[7]);
        Op o = make(op, data, w, h);
        long until = System.nanoTime() + warm * 1000000L;
        int k = 0;
        while (System.nanoTime() < until || k < 3) { sink = o.run(); k++; }
        List<Double> t = new ArrayList<>();
        int batch = op.equals("probe") ? 200 : 1;
        until = System.nanoTime() + measure * 1000000L;
        while (System.nanoTime() < until || t.size() < min) {
            long s = System.nanoTime();
            for (int i = 0; i < batch; i++) sink = o.run();
            t.add((System.nanoTime() - s) / 1e6 / batch);
        }
        Collections.sort(t);
        int n = t.size();
        System.out.println(String.format(Locale.ROOT, "steady\t%s\t%s\t%s\tn=%d\tmed=%.4f\tp10=%.4f\tp90=%.4f\tmin=%.4f\tmax=%.4f",
            vm, op, name, n, t.get(n / 2), t.get(n / 10), t.get(Math.min(n - 1, n * 9 / 10)), t.get(0), t.get(n - 1)));
    }
}
