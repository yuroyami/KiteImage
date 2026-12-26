import coil3.*;
import coil3.decode.*;
import coil3.memory.MemoryCache;
import coil3.request.*;
import java.util.Base64;

/** Cost of a memory hit for a data URI, and how large the retained key is. */
public class Probe7 {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    public static void main(String[] a) throws Exception {
        var mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        Decoder.Factory dec = (r, o, il) -> cont -> new DecodeResult(new ColorImage(1, 5, 5, 100L, true), false);
        for (int kb : new int[]{4, 100, 1000}) {
            MemoryCache mc = new MemoryCache.Builder().maxSizeBytes(1_000_000L).build();
            ImageLoader l = ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false).memoryCache(mc).diskCache((coil3.disk.DiskCache) null)
                .coroutineContext(kotlin.coroutines.EmptyCoroutineContext.INSTANCE).components(new ComponentRegistry.Builder().add(dec).build()).build();
            String s = "data:image/png;base64," + Base64.getEncoder().encodeToString(new byte[kb * 1000]);
            ImageLoaders.executeBlocking(l, new ImageRequest.Builder(CTX).data(s).build());
            int n = 300; long best = Long.MAX_VALUE, bytes = 0; int hits = 0; long id = Thread.currentThread().threadId();
            for (int i = 0; i < n; i++) {
                ImageRequest r = new ImageRequest.Builder(CTX).data(s).build();
                long b0 = mx.getThreadAllocatedBytes(id), t0 = System.nanoTime();
                ImageResult res = ImageLoaders.executeBlocking(l, r);
                long t = System.nanoTime() - t0; bytes += mx.getThreadAllocatedBytes(id) - b0; best = Math.min(best, t);
                if (((SuccessResult) res).getDataSource() == DataSource.MEMORY_CACHE) hits++;
            }
            System.out.printf("%5d KB image as data URI: hits=%d/%d  allocated per hit=%,d bytes  best time per hit=%,d us  key length=%,d chars  size counted by the cache=%d%n",
                kb, hits, n, bytes / n, best / 1000, mc.getKeys().iterator().next().getKey().length(), mc.getSize());
        }
        System.exit(0);
    }
}
