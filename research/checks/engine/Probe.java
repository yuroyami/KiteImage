import coil3.*;
import coil3.decode.*;
import coil3.fetch.*;
import coil3.intercept.Interceptor;
import coil3.memory.MemoryCache;
import coil3.request.*;
import coil3.size.*;
import coil3.target.Target;
import coil3.util.Logger;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.jvm.JvmClassMappingKt;
import kotlinx.coroutines.*;

public class Probe {
    static final List<String> log = Collections.synchronizedList(new ArrayList<>());
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    static coil3.Image img(int c) { return new ColorImage(c, 10, 10, 400L, true); }
    static void head(String s) { System.out.println("\n### " + s); }
    static void flush() { System.out.println("   " + String.join(" > ", new ArrayList<>(log))); log.clear(); }

    record T(String n) implements Target {
        public void onStart(coil3.Image p) { log.add(n + ".target.onStart(" + (p == null ? "null" : "placeholder") + ")"); }
        public void onError(coil3.Image e) { log.add(n + ".target.onError"); }
        public void onSuccess(coil3.Image r) { log.add(n + ".target.onSuccess"); }
    }
    static class L implements ImageRequest.Listener {
        final String n; final boolean boom;
        L(String n, boolean boom) { this.n = n; this.boom = boom; }
        public void onStart(ImageRequest r) { log.add(n + ".onStart"); }
        public void onCancel(ImageRequest r) { log.add(n + ".onCancel"); }
        public void onError(ImageRequest r, ErrorResult e) { log.add(n + ".onError(" + e.getThrowable().getClass().getSimpleName() + ")"); }
        public void onSuccess(ImageRequest r, SuccessResult s) { log.add(n + ".onSuccess(" + s.getDataSource() + ")"); if (boom) throw new IllegalStateException("listener bug"); }
    }
    static class E extends coil3.EventListener {
        public void onStart(ImageRequest r) { log.add("ev.onStart"); }
        public void resolveSizeStart(ImageRequest r, SizeResolver s) { log.add("ev.sizeStart"); }
        public void resolveSizeEnd(ImageRequest r, Size s) { log.add("ev.sizeEnd"); }
        public void mapStart(ImageRequest r, Object i) { log.add("ev.mapStart"); }
        public void mapEnd(ImageRequest r, Object o) { log.add("ev.mapEnd"); }
        public void keyStart(ImageRequest r, Object i) { log.add("ev.keyStart"); }
        public void keyEnd(ImageRequest r, String o) { log.add("ev.keyEnd"); }
        public void fetchStart(ImageRequest r, Fetcher f, Options o) { log.add("ev.fetchStart"); }
        public void fetchEnd(ImageRequest r, Fetcher f, Options o, FetchResult x) { log.add("ev.fetchEnd"); }
        public void onSuccess(ImageRequest r, SuccessResult s) { log.add("ev.onSuccess"); }
        public void onError(ImageRequest r, ErrorResult s) { log.add("ev.onError"); }
        public void onCancel(ImageRequest r) { log.add("ev.onCancel"); }
    }
    /** Handles every http(s) uri and returns a ready image, so no Skia natives are needed. */
    static Fetcher.Factory<coil3.Uri> net(AtomicInteger n, long sleepMs, java.util.function.Consumer<Options> peek) {
        return (data, options, loader) -> {
            if (data.getScheme() == null || !data.getScheme().startsWith("http")) return null;
            return cont -> {
                if (peek != null) peek.accept(options);
                n.incrementAndGet();
                if (sleepMs > 0) { try { Thread.sleep(sleepMs); } catch (InterruptedException e) { throw new RuntimeException(e); } }
                return new ImageFetchResult(img(0xFF00FF00), false, DataSource.NETWORK);
            };
        };
    }
    static ImageLoader.Builder builder() {
        return ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false)
            .mainCoroutineContext((kotlin.coroutines.CoroutineContext) Dispatchers.getUnconfined())
            .memoryCache(new MemoryCache.Builder().maxSizeBytes(50_000_000L).build())
            .diskCache((coil3.disk.DiskCache) null);
    }
    static ImageLoader.Builder comps(ImageLoader.Builder b, java.util.function.Consumer<ComponentRegistry.Builder> f) {
        ComponentRegistry.Builder cb = new ComponentRegistry.Builder(); f.accept(cb); return b.components(cb.build());
    }
    static ImageRequest.Builder req(Object d) { return new ImageRequest.Builder(CTX).data(d); }
    static ImageResult await(Disposable d) throws Exception {
        long end = System.currentTimeMillis() + 5000;
        while (!d.getJob().isCompleted() && System.currentTimeMillis() < end) Thread.sleep(2);
        return d.getJob().isCancelled() ? null : d.getJob().getCompleted();
    }

    public static void main(String[] a) throws Exception {
        var UriK = JvmClassMappingKt.getKotlinClass(coil3.Uri.class);

        head("1. Uri parsing of raw strings");
        for (String s : new String[]{"/files/\u00dcn\u00ef code.jpg", "/files/\u00dcn\u00ef%20code.jpg", "/files/\u65e5\u672c%20\u8a9e.jpg", "/files/50%-10 off.jpg", "/files/a#b.jpg", "/files/what?.jpg", "/files/100%25.jpg"})
            System.out.println("   " + s + "  ->  filePath=" + UriKt.getFilePath(UriKt.toUri(s)));
        coil3.Uri enc = UriKt.toUri("https://e.com/a%2Fb%20c?q=1%262");
        System.out.println("   newBuilder().build(): " + enc + "  ->  " + enc.newBuilder().build());
        System.out.println("   toUri(\"/a.jpg\") == toUri(\"file:///a.jpg\"): " + UriKt.toUri("/a.jpg").equals(UriKt.toUri("file:///a.jpg")));

        head("2. Event order: miss then hit (enqueue, main = Unconfined)");
        AtomicInteger n = new AtomicInteger(); AtomicInteger ph = new AtomicInteger();
        ImageLoader l = comps(builder(), c -> c.add(net(n, 0, null), UriK)).eventListenerFactory(r -> new E()).build();
        java.util.function.Supplier<ImageRequest> rq = () -> req("https://e.com/1.jpg").target(new T("r")).listener(new L("listener", false))
            .placeholder((ImageRequest r) -> { ph.incrementAndGet(); return img(1); }).build();
        await(l.enqueue(rq.get())); flush();
        Disposable hit = l.enqueue(rq.get());
        System.out.println("   hit complete when enqueue() returns: " + hit.getJob().isCompleted()); flush();
        System.out.println("   placeholder factory calls after 1 miss + 1 hit: " + ph.get() + ", fetches: " + n.get());

        head("3. Loader-level extras as seen by Options off Android");
        Extras.Key<String> key = new Extras.Key<>("key-default");
        ImageLoader.Builder b3 = comps(builder(), c -> c.add(net(n, 0, o -> System.out.println("   Options: maxBitmapSize=" + ImageRequestsKt.getMaxBitmapSize(o)
            + "  custom=" + ExtrasKt.getExtra(o, key))), UriK));
        ImageRequestsKt.maxBitmapSize(b3, SizeKt.Size(100, 100)); b3.getExtras().set(key, "from-loader");
        ImageLoader l3 = b3.build();
        SuccessResult s3 = (SuccessResult) ImageLoaders.executeBlocking(l3, req("https://e.com/3.jpg").build());
        System.out.println("   Request: maxBitmapSize=" + ImageRequestsKt.getMaxBitmapSize(s3.getRequest()) + "  custom=" + ExtrasKt.getExtra(s3.getRequest(), key));
        ImageRequest.Builder un = req("https://e.com/3b.jpg"); un.getExtras().set(key, null);
        System.out.println("   request sets the extra to null, resolved value=" + ExtrasKt.getExtra(((SuccessResult) ImageLoaders.executeBlocking(l3, un.build())).getRequest(), key));
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile(java.nio.file.Path.of(a[0]), "probe", ".bin");
        Decoder.Factory dec = (r, o, il) -> cont -> new DecodeResult(img(0xFF0000FF), false);
        ImageLoader.Builder b3c = comps(builder(), c -> c.add(dec)); ImageRequestsKt.addLastModifiedToFileCacheKey(b3c, true);
        SuccessResult f1 = (SuccessResult) ImageLoaders.executeBlocking(b3c.build(), req(tmp.toFile()).build());
        SuccessResult f2 = (SuccessResult) ImageLoaders.executeBlocking(comps(builder(), c -> c.add(dec)).build(), ImageRequestsKt.addLastModifiedToFileCacheKey(req(tmp.toFile()), true).build());
        System.out.println("   addLastModifiedToFileCacheKey on loader : key ends with \"" + tail(f1) + "\"");
        System.out.println("   addLastModifiedToFileCacheKey on request: key ends with \"" + tail(f2) + "\"");

        head("4. Documented TimeoutInterceptor");
        Interceptor timeout = (chain, cont) -> TimeoutKt.withTimeout(150L, (sc, c2) -> chain.proceed((Continuation) c2), (Continuation) cont);
        Fetcher.Factory<coil3.Uri> slow = (d, o, il) -> cont -> DelayKt.delay(60_000L, (Continuation) cont);
        ImageLoader l4 = comps(builder(), c -> { c.add(timeout); c.add(slow, UriK); }).build();
        Disposable d4 = l4.enqueue(req("https://e.com/4.jpg").target(new T("r")).listener(new L("listener", false)).error(img(2)).build());
        await(d4); System.out.println("   job.isCancelled=" + d4.getJob().isCancelled()); flush();
        try { System.out.println("   execute returned " + ImageLoaders.executeBlocking(l4, req("https://e.com/4.jpg").error(img(2)).build())); }
        catch (Throwable t) { System.out.println("   execute threw " + t.getClass().getName()); }

        head("5. A listener that throws in onSuccess");
        ImageLoader l5 = comps(builder(), c -> c.add(net(n, 0, null), UriK)).build();
        ImageResult r5 = await(l5.enqueue(req("https://e.com/5.jpg").target(new T("r")).listener(new L("listener", true)).build()));
        flush(); System.out.println("   result: " + r5.getClass().getSimpleName());

        head("6. An EventListener.Factory that throws");
        AtomicInteger logged = new AtomicInteger();
        Logger lg = new Logger() { public Logger.Level getMinLevel() { return Logger.Level.Verbose; } public void setMinLevel(Logger.Level x) {}
            public void log(String t, Logger.Level lv, String m, Throwable th) { if (lv.compareTo(Logger.Level.Info) >= 0) { logged.incrementAndGet(); System.out.println("   logged: " + lv + " " + m + " " + th); } } };
        ImageLoader l6 = comps(builder(), c -> c.add(net(n, 0, null), UriK)).logger(lg).eventListenerFactory(r -> { throw new IllegalStateException("factory bug"); }).build();
        Disposable d6 = l6.enqueue(req("https://e.com/6.jpg").target(new T("r")).listener(new L("listener", false)).build());
        await(d6); System.out.println("   callbacks=" + log + " logged=" + logged.get() + " job.isCancelled=" + d6.getJob().isCancelled()); log.clear();

        head("7. Eight identical requests at the same time");
        AtomicInteger n7 = new AtomicInteger();
        ImageLoader l7 = comps(builder(), c -> c.add(net(n7, 200, null), UriK)).build();
        List<Disposable> ds = new ArrayList<>(); for (int i = 0; i < 8; i++) ds.add(l7.enqueue(req("https://e.com/7.jpg").build()));
        for (Disposable d : ds) await(d); System.out.println("   fetches run: " + n7.get());

        head("8. Variant leaks through the memory key (per-request decoderFactory)");
        ImageLoader l8 = comps(builder(), c -> c.add(dec)).build();
        ImageLoaders.executeBlocking(l8, req(tmp.toFile()).decoderFactory(new BlackholeDecoder.Factory()).build());
        SuccessResult r8 = (SuccessResult) ImageLoaders.executeBlocking(l8, req(tmp.toFile()).build());
        System.out.println("   second, normal request: source=" + r8.getDataSource() + " image=" + r8.getImage());

        head("9. User Mapper<Uri, _> with String data and with Uri data");
        AtomicInteger m9 = new AtomicInteger();
        coil3.map.Mapper<coil3.Uri, coil3.Uri> um = (d, o) -> { m9.incrementAndGet(); return null; };
        ImageLoader l9 = comps(builder(), c -> { c.add(um, UriK); c.add(net(n, 0, null), UriK); }).build();
        ImageLoaders.executeBlocking(l9, req("https://e.com/9.jpg").build()); System.out.println("   String data: mapper calls=" + m9.getAndSet(0));
        ImageLoaders.executeBlocking(l9, req(UriKt.toUri("https://e.com/9b.jpg")).build()); System.out.println("   Uri data:    mapper calls=" + m9.get());

        head("10. An interceptor that replaces the listener");
        Interceptor swap = (chain, cont) -> chain.withRequest(chain.getRequest().newBuilder(CTX).listener(new L("NEW", false)).build()).proceed(cont);
        ImageLoader l10 = comps(builder(), c -> { c.add(swap); c.add(net(n, 0, null), UriK); }).build();
        await(l10.enqueue(req("https://e.com/10.jpg").listener(new L("OLD", false)).build())); flush();

        head("11. After shutdown()");
        l5.shutdown();
        System.out.println("   execute -> " + ImageLoaders.executeBlocking(l5, req("https://e.com/11.jpg").build()).getClass().getSimpleName());
        Disposable d11 = l5.enqueue(req("https://e.com/11.jpg").target(new T("r")).listener(new L("listener", false)).build());
        System.out.println("   enqueue -> job.isCancelled=" + d11.getJob().isCancelled() + ", callbacks=" + log); log.clear();

        head("12a. Explicit size + EXACT, fetcher returns a ready image of another size");
        String url = "https://images.example.com/photos/2026/12/25/some-photo-id-1234567890.jpg?w=400&h=300";
        AtomicInteger n12 = new AtomicInteger(); AtomicInteger ok = new AtomicInteger();
        ImageLoader l12 = comps(builder(), c -> c.add(net(n12, 0, null), UriK)).build();
        for (int k = 0; k < 10; k++) await(l12.enqueue(req(url).size(400, 300).build()));
        System.out.println("   10 requests one after another, precision unset (EXACT): fetches=" + n12.getAndSet(0));
        for (int k = 0; k < 10; k++) await(l12.enqueue(req(url).size(400, 300).precision(Precision.INEXACT).build()));
        System.out.println("   10 requests one after another, INEXACT:                 fetches=" + n12.getAndSet(0));

        head("12b. Bytes allocated per memory cache hit (C1, no escape analysis)");
        var mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().threadId();
        Target t12 = new Target() { public void onStart(coil3.Image p) {} public void onError(coil3.Image e) {} public void onSuccess(coil3.Image r) { ok.incrementAndGet(); } };
        SuccessResult first = (SuccessResult) ImageLoaders.executeBlocking(l12, req(url).build());
        MemoryCache mc = l12.getMemoryCache(); MemoryCache.Key mk = first.getMemoryCacheKey(); n12.set(0);
        java.util.function.Supplier<ImageRequest> one = () -> req(url).size(400, 300).precision(Precision.INEXACT).target(t12).build();
        Continuation<ImageResult> k0 = new Continuation<>() {
            final kotlin.coroutines.CoroutineContext c = JobKt.Job(null);
            public kotlin.coroutines.CoroutineContext getContext() { return c; }
            public void resumeWith(Object o) { throw new IllegalStateException("suspended"); }
        };
        AtomicInteger mem = new AtomicInteger();
        String[] names = {"build ImageRequest only", "build + enqueue (hit)", "build + execute (hit)", "memoryCache[key] only", "String.toUri() only"};
        Runnable[] rs = { () -> one.get(), () -> l12.enqueue(one.get()),
            () -> { if (((SuccessResult) l12.execute(one.get(), k0)).getDataSource() == DataSource.MEMORY_CACHE) mem.incrementAndGet(); },
            () -> mc.get(mk), () -> UriKt.toUri(url) };
        for (int i = 0; i < rs.length; i++) {
            for (int k = 0; k < 500; k++) rs[i].run();
            long b0 = mx.getThreadAllocatedBytes(tid); for (int k = 0; k < 2000; k++) rs[i].run(); long b1 = mx.getThreadAllocatedBytes(tid);
            long best = Long.MAX_VALUE; for (int r = 0; r < 15; r++) { long t0 = System.nanoTime(); for (int k = 0; k < 300; k++) rs[i].run(); best = Math.min(best, System.nanoTime() - t0); }
            System.out.printf("   %-26s %5d bytes   best batch %.2f us%n", names[i], (b1 - b0) / 2000, best / 300.0 / 1000);
        }
        System.out.println("   target.onSuccess calls: " + ok.get() + ", execute results from MEMORY_CACHE: " + mem.get() + ", fetches: " + n12.get());

        head("13. Which throwables become results");
        Fetcher.Factory<coil3.Uri> oom = (d, o, il) -> cont -> { throw new OutOfMemoryError("simulated"); };
        ImageLoader l13 = comps(builder(), c -> c.add(oom, UriK)).build();
        System.out.println("   fetcher throws OutOfMemoryError -> " + ((ErrorResult) ImageLoaders.executeBlocking(l13, req("https://e.com/13.jpg").build())).getThrowable());
        try { System.out.println("   error{} factory throws -> " + ImageLoaders.executeBlocking(l13, req("https://e.com/13.jpg").error((ImageRequest r) -> { throw new IllegalStateException("error factory bug"); }).build())); }
        catch (Throwable t) { System.out.println("   error{} factory throws -> execute threw " + t); }
        Fetcher.Factory<coil3.Uri> foreign = (d, o, il) -> cont -> { throw new java.util.concurrent.CancellationException("some library cancelled its own work"); };
        ImageLoader l13b = comps(builder(), c -> c.add(foreign, UriK)).build();
        try { System.out.println("   fetcher throws a foreign CancellationException -> " + ImageLoaders.executeBlocking(l13b, req("https://e.com/13.jpg").listener(new L("listener", false)).build())); }
        catch (Throwable t) { System.out.println("   fetcher throws a foreign CancellationException -> execute threw " + t); }
        flush();
        java.nio.file.Files.delete(tmp);
        System.exit(0);
    }
    static String tail(SuccessResult r) { String k = r.getMemoryCacheKey().getKey(); return k.substring(k.lastIndexOf(".bin")); }
}
