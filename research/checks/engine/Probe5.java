import coil3.*;
import coil3.decode.*;
import coil3.fetch.*;
import coil3.memory.MemoryCache;
import coil3.request.*;
import java.util.concurrent.*;
import kotlin.jvm.JvmClassMappingKt;
import kotlinx.coroutines.*;
import okio.*;

/** Cancels a request while its fetch or decode is running and looks at what is left in the memory cache. */
public class Probe5 {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { throw new RuntimeException(e); } }
    public static void main(String[] a) throws Exception {
        var UriK = JvmClassMappingKt.getKotlinClass(coil3.Uri.class);
        ExecutorService main = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "main-ish"); t.setDaemon(true); return t; });
        for (String mode : new String[]{"decoder", "fetcher returns ready image"}) {
            CountDownLatch busy = new CountDownLatch(1); int[] done = {0};
            Fetcher.Factory<coil3.Uri> f = (d, o, il) -> !"https".equals(d.getScheme()) ? null : cont -> {
                if (mode.equals("decoder")) return new SourceFetchResult(ImageSourceKt.ImageSource(new Buffer().writeUtf8("x"), FileSystem.SYSTEM, null), "image/x", DataSource.NETWORK);
                busy.countDown(); sleep(150); done[0]++; return new ImageFetchResult(new ColorImage(1, 5, 5, 100L, true), false, DataSource.NETWORK); };
            Decoder.Factory dec = (r, o, il) -> cont -> { busy.countDown(); sleep(150); done[0]++; return new DecodeResult(new ColorImage(1, 5, 5, 100L, true), false); };
            MemoryCache mc = new MemoryCache.Builder().maxSizeBytes(1_000_000L).build();
            ImageLoader l = ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false).memoryCache(mc).diskCache((coil3.disk.DiskCache) null)
                .mainCoroutineContext(ExecutorsKt.from((Executor) main)).components(new ComponentRegistry.Builder().add(f, UriK).add(dec).build()).build();
            Disposable d = l.enqueue(new ImageRequest.Builder(CTX).data("https://e.com/a.jpg").build());
            busy.await(); d.dispose(); sleep(400);
            System.out.println(mode + ": cancelled while running; work finished anyway=" + (done[0] == 1) + "; job cancelled=" + d.getJob().isCancelled() + "; images kept in the memory cache=" + mc.getKeys().size());
        }
        System.exit(0);
    }
}
