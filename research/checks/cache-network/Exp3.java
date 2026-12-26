import coil3.Extras;
import coil3.PlatformContext;
import coil3.disk.DiskCache;
import coil3.network.*;
import coil3.request.CachePolicy;
import coil3.request.Options;
import coil3.size.*;
import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import kotlin.LazyKt;
import kotlin.coroutines.Continuation;
import kotlin.jvm.functions.Function2;
import kotlinx.coroutines.*;
import kotlinx.coroutines.future.FutureKt;
import okhttp3.OkHttpClient;
import okio.FileSystem;
import okio.Path;

@SuppressWarnings({"unchecked", "rawtypes"})
public class Exp3 {
    static final int CHUNKS = 40, CHUNK = 256 * 1024;
    static final AtomicInteger sent = new AtomicInteger(), bodies = new AtomicInteger(), maxBodies = new AtomicInteger();
    static volatile String end = "";
    static volatile long started;

    static CompletableFuture<Object> start(String url, DiskCache d, NetworkClient c) {
        Options o = new Options(PlatformContext.INSTANCE, Size.ORIGINAL, Scale.FIT, Precision.EXACT, null, FileSystem.SYSTEM,
            CachePolicy.ENABLED, CachePolicy.ENABLED, CachePolicy.ENABLED, Extras.EMPTY);
        ConnectivityChecker on = () -> true;
        NetworkFetcher f = new NetworkFetcher(url, o, LazyKt.lazyOf(c), LazyKt.lazyOf(d), LazyKt.lazyOf(CacheStrategy.DEFAULT),
            LazyKt.lazyOf(on), LazyKt.lazyOf(ConcurrentRequestStrategy.UNCOORDINATED));
        return (CompletableFuture<Object>) (CompletableFuture) FutureKt.future(GlobalScope.INSTANCE, Dispatchers.getIO(), CoroutineStart.DEFAULT,
            (Function2) (s, k) -> f.fetch((Continuation) k));
    }

    public static void main(String[] a) throws Exception {
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        srv.createContext("/", ex -> {
            int now = 0; boolean counted = false;
            try {
                ex.getResponseHeaders().add("Content-Type", "image/png");
                ex.sendResponseHeaders(200, (long) CHUNKS * CHUNK);
                now = bodies.incrementAndGet(); counted = true; maxBodies.accumulateAndGet(now, Math::max);
                OutputStream os = ex.getResponseBody(); byte[] b = new byte[CHUNK];
                for (int i = 0; i < CHUNKS; i++) { os.write(b); os.flush(); sent.addAndGet(CHUNK); Thread.sleep(25); }
                os.close(); end = "finished normally after " + (System.nanoTime() - started) / 1_000_000 + " ms";
            } catch (Exception e) { end = "aborted by client after " + (System.nanoTime() - started) / 1_000_000 + " ms: " + e.getMessage(); }
            finally { if (counted) bodies.decrementAndGet(); }
        });
        srv.start();
        String base = "http://127.0.0.1:" + srv.getAddress().getPort() + "/";
        OkHttpClient ok = new OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).build();
        NetworkClient client = coil3.network.okhttp.OkHttpNetworkFetcher.asNetworkClient(ok);
        DiskCache d = new DiskCache.Builder().directory(Path.get(new File(a[0], "okhttp"))).maxSizeBytes(500_000_000).build();

        started = System.nanoTime();
        CompletableFuture<Object> f = start(base + "one", d, client);
        Thread.sleep(300);
        int at = sent.get(); f.cancel(true); long tc = (System.nanoTime() - started) / 1_000_000;
        while (end.isEmpty()) Thread.sleep(20);
        System.out.println("N1 cancelled at " + tc + " ms with " + at / 1024 + " KB sent; server then sent " + sent.get() / 1024 + " of " + CHUNKS * CHUNK / 1024 + " KB and " + end);
        Thread.sleep(200);
        System.out.println("N1 entry on disk after the cancelled download: " + (d.openSnapshot(base + "one") != null));

        List<CompletableFuture<Object>> all = new ArrayList<>();
        for (int i = 0; i < 12; i++) all.add(start(base + "p" + i, d, client));
        for (var x : all) x.get();
        System.out.println("N2 12 parallel images from one host, OkHttp maxRequestsPerHost=" + ok.dispatcher().getMaxRequestsPerHost() + ": bodies in flight at once=" + maxBodies.get());
        srv.stop(0);
        ok.dispatcher().executorService().shutdown(); ok.connectionPool().evictAll();
        System.exit(0);
    }
}
