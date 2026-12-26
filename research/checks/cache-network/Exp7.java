import coil3.Extras;
import coil3.PlatformContext;
import coil3.disk.DiskCache;
import coil3.fetch.SourceFetchResult;
import coil3.network.*;
import coil3.request.CachePolicy;
import coil3.request.Options;
import coil3.size.*;
import com.sun.net.httpserver.HttpServer;
import io.ktor.client.HttpClient;
import io.ktor.client.HttpClientJvmKt;
import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import kotlin.LazyKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.jvm.functions.Function2;
import kotlinx.coroutines.*;
import kotlinx.coroutines.future.FutureKt;
import okio.FileSystem;
import okio.Path;

/** The Ktor module with the engine that Ktor finds on the class path, as KtorNetworkFetcherFactory() does. */
@SuppressWarnings({"unchecked", "rawtypes"})
public class Exp7 {
    static final int CHUNKS = 40, CHUNK = 256 * 1024;
    static final AtomicInteger sent = new AtomicInteger(), bodies = new AtomicInteger(), maxBodies = new AtomicInteger(), small = new AtomicInteger();
    static volatile String end = "", lastHeader = "";
    static final Set<Integer> ports = ConcurrentHashMap.newKeySet();
    static volatile long started;

    static CompletableFuture<Object> start(String url, DiskCache d, NetworkClient c, CachePolicy net) {
        Options o = new Options(PlatformContext.INSTANCE, Size.ORIGINAL, Scale.FIT, Precision.EXACT, null, FileSystem.SYSTEM,
            CachePolicy.ENABLED, CachePolicy.ENABLED, net, Extras.EMPTY);
        ConnectivityChecker on = () -> true;
        NetworkFetcher f = new NetworkFetcher(url, o, LazyKt.lazyOf(c), LazyKt.lazyOf(d), LazyKt.lazyOf(CacheStrategy.DEFAULT),
            LazyKt.lazyOf(on), LazyKt.lazyOf(ConcurrentRequestStrategy.UNCOORDINATED));
        return (CompletableFuture<Object>) (CompletableFuture) FutureKt.future(GlobalScope.INSTANCE, Dispatchers.getIO(), CoroutineStart.DEFAULT,
            (Function2) (s, k) -> f.fetch((Continuation) k));
    }

    static String get(CompletableFuture<Object> f) {
        try { SourceFetchResult r = (SourceFetchResult) f.get(60, TimeUnit.SECONDS);
            String s = r.getDataSource() + " '" + r.getSource().source().readUtf8() + "'"; r.getSource().close(); return s.length() > 90 ? s.substring(0, 90) : s;
        } catch (ExecutionException e) { Throwable t = e.getCause(); return t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).split("\n")[0]; }
        catch (Exception e) { return e.toString(); }
    }

    public static void main(String[] a) throws Exception {
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        srv.createContext("/small", ex -> { small.incrementAndGet(); ports.add(ex.getRemoteAddress().getPort()); lastHeader = String.valueOf(ex.getRequestHeaders().get("Cache-Control"));
            byte[] b = "IMAGE".getBytes(); ex.getResponseHeaders().add("Content-Type", "image/png"); ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close(); });
        srv.createContext("/slow", ex -> { try {
            ex.getResponseHeaders().add("Content-Type", "image/png"); ex.sendResponseHeaders(200, 20);
            OutputStream os = ex.getResponseBody(); for (int i = 0; i < 20; i++) { os.write('x'); os.flush(); Thread.sleep(1000); } os.close(); } catch (Exception e) { } });
        srv.createContext("/big", ex -> {
            boolean counted = false;
            try {
                ex.getResponseHeaders().add("Content-Type", "image/png");
                ex.sendResponseHeaders(200, (long) CHUNKS * CHUNK);
                int now = bodies.incrementAndGet(); counted = true; maxBodies.accumulateAndGet(now, Math::max);
                OutputStream os = ex.getResponseBody(); byte[] b = new byte[CHUNK];
                for (int i = 0; i < CHUNKS; i++) { os.write(b); os.flush(); sent.addAndGet(CHUNK); Thread.sleep(25); }
                os.close(); end = "finished normally after " + (System.nanoTime() - started) / 1_000_000 + " ms";
            } catch (Exception e) { end = "aborted by client after " + (System.nanoTime() - started) / 1_000_000 + " ms: " + e.getMessage(); }
            finally { if (counted) bodies.decrementAndGet(); }
        });
        srv.start();
        String base = "http://127.0.0.1:" + srv.getAddress().getPort();
        HttpClient ktor = HttpClientJvmKt.HttpClient(cfg -> Unit.INSTANCE);
        System.out.println("engine: " + ktor.getEngine().getClass().getName());
        NetworkClient client = coil3.network.ktor3.KtorNetworkFetcher.asNetworkClient(ktor);
        DiskCache d = new DiskCache.Builder().directory(Path.get(new File(a[0], "ktor-" + ktor.getEngine().getClass().getSimpleName()))).maxSizeBytes(500_000_000).build();
        d.clear();

        System.out.println("K1 network policy DISABLED: result " + get(start(base + "/small", d, client, CachePolicy.DISABLED)) + "; requests at the server: " + small.get() + "; Cache-Control received: " + lastHeader);

        started = System.nanoTime();
        CompletableFuture<Object> f = start(base + "/big1", d, client, CachePolicy.ENABLED);
        Thread.sleep(400);
        int at = sent.get(); f.cancel(true); long tc = (System.nanoTime() - started) / 1_000_000;
        for (int i = 0; i < 300 && end.isEmpty(); i++) Thread.sleep(20);
        System.out.println("K2 cancelled at " + tc + " ms with " + at / 1024 + " KB sent; server sent " + sent.get() / 1024 + " of " + CHUNKS * CHUNK / 1024 + " KB and " + end);
        Thread.sleep(200);
        System.out.println("K2 entry on disk after the cancelled download: " + (d.openSnapshot(base + "/big1") != null));

        List<CompletableFuture<Object>> all = new ArrayList<>();
        maxBodies.set(0);
        for (int i = 0; i < 12; i++) all.add(start(base + "/bigp" + i, d, client, CachePolicy.ENABLED));
        for (var x : all) x.get();
        System.out.println("K3 12 parallel images from one host: bodies in flight at once=" + maxBodies.get());

        ports.clear(); int before = small.get();
        for (int i = 0; i < 6; i++) { get(start(base + "/small" + i, d, client, CachePolicy.ENABLED)); Thread.sleep(30); }
        System.out.println("K5 six images from one host, one after the other: requests=" + (small.get() - before) + ", connections=" + ports.size());

        long t0 = System.nanoTime();
        System.out.println("K4 body that takes 20 s, one byte per second: " + get(start(base + "/slow", d, client, CachePolicy.ENABLED)) + " after " + (System.nanoTime() - t0) / 1_000_000 + " ms");
        srv.stop(0);
        System.exit(0);
    }
}
