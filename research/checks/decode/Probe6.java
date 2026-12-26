import coil3.*; import coil3.request.*; import coil3.size.*; import coil3.memory.MemoryCache;
import java.nio.file.Files; import org.jetbrains.skia.Bitmap;
/** Does native pixel memory of dropped or evicted results come back without help? */
public class Probe6 {
    static double rss() throws Exception { for (String l : Files.readAllLines(java.nio.file.Path.of("/proc/self/status"))) if (l.startsWith("VmRSS")) return Long.parseLong(l.replaceAll("[^0-9]", "")) / 1024.0; return -1; }
    static long gcs() { long n = 0; for (var b : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) n += b.getCollectionCount(); return n; }
    public static void main(String[] a) throws Exception {
        String mode = a[1]; int n = Integer.parseInt(a[2]);
        ImageLoader.Builder lb = new ImageLoader.Builder(PlatformContext.INSTANCE);
        if (mode.equals("cache20")) lb.memoryCache(() -> new MemoryCache.Builder().maxSizeBytes(20L << 20).build()); else lb.memoryCache(() -> null);
        ImageLoader l = lb.build(); double max = 0, start = -1; long g0 = 0; int i;
        for (i = 0; i < n; i++) {
            ImageRequest r = new ImageRequest.Builder(PlatformContext.INSTANCE).data(new java.io.File(a[0])).size(Size.ORIGINAL).memoryCacheKey("k" + i).build();
            Bitmap b = ((BitmapImage) ImageLoaders.executeBlocking(l, r).getImage()).getBitmap();
            if (mode.equals("close")) b.close();
            if (i == 4) { System.gc(); Thread.sleep(300); start = rss(); g0 = gcs(); }
            double v = rss(); if (i > 4) max = Math.max(max, v); if (v > 3000) { System.out.println("   stopped at the 3000 MB guard"); break; }
        }
        Runtime rt = Runtime.getRuntime();
        System.out.printf("%-8s %d images of 5.6 MB: process %.0f MB after warm-up, highest %.0f MB, garbage collections %d, heap in use %.0f MB%n", mode, i, start, max, gcs() - g0, (rt.totalMemory() - rt.freeMemory()) / 1048576.0);
        System.exit(0);
    }
}
