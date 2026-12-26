import coil3.ColorImage;
import coil3.Extras;
import coil3.PlatformContext;
import coil3.disk.DiskCache;
import coil3.fetch.FetchResult;
import coil3.fetch.SourceFetchResult;
import coil3.memory.MemoryCache;
import coil3.network.*;
import coil3.network.cachecontrol.CacheControlCacheStrategy;
import coil3.request.CachePolicy;
import coil3.request.Options;
import coil3.size.Precision;
import coil3.size.Scale;
import coil3.size.Size;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import kotlin.LazyKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.jvm.functions.Function2;
import kotlinx.coroutines.BuildersKt;
import okio.BufferedSink;
import okio.FileSystem;
import okio.ForwardingFileSystem;
import okio.Okio;
import okio.Path;

@SuppressWarnings({"unchecked", "rawtypes"})
public class Exp {
    static File root;

    static class Body implements NetworkResponseBody {
        final byte[] data; final boolean once; boolean consumed; Runnable midWrite;
        Body(String s, boolean once) { this.data = s.getBytes(StandardCharsets.UTF_8); this.once = once; }
        private boolean begin() {
            if (consumed) { if (once) throw new IllegalStateException("response body can only be read once"); return false; }
            consumed = true; return true;
        }
        public Object writeTo(BufferedSink sink, Continuation<? super Unit> c) {
            if (begin()) { try { sink.write(data); } catch (java.io.IOException e) { throw new RuntimeException(e); } }
            return Unit.INSTANCE;
        }
        public Object writeTo(FileSystem fs, Path path, Continuation<? super Unit> c) {
            if (begin()) {
                try {
                    BufferedSink s = Okio.buffer(fs.sink(path));
                    s.write(data);
                    if (midWrite != null) midWrite.run();
                    s.close();
                } catch (java.io.IOException e) { throw new RuntimeException(e); }
            }
            return Unit.INSTANCE;
        }
        public void close() {}
    }

    static class Client implements NetworkClient {
        final List<NetworkRequest> log = Collections.synchronizedList(new ArrayList<>());
        final AtomicInteger active = new AtomicInteger(), maxActive = new AtomicInteger();
        Function<NetworkRequest, NetworkResponse> handler;
        Client(Function<NetworkRequest, NetworkResponse> h) { handler = h; }
        public <T> Object executeRequest(NetworkRequest request,
                Function2<? super NetworkResponse, ? super Continuation<? super T>, ? extends Object> block,
                Continuation<? super T> cont) {
            log.add(request);
            int a = active.incrementAndGet();
            maxActive.accumulateAndGet(a, Math::max);
            try {
                NetworkResponse r = handler.apply(request);
                return ((Function2) block).invoke(r, cont);
            } finally { active.decrementAndGet(); }
        }
        String headers(int i) { return log.get(i).getHeaders().asMap().toString(); }
    }

    static NetworkHeaders headers(String... kv) {
        NetworkHeaders.Builder b = new NetworkHeaders.Builder();
        for (int i = 0; i < kv.length; i += 2) b.add(kv[i], kv[i + 1]);
        return b.build();
    }
    static NetworkResponse resp(int code, NetworkHeaders h, NetworkResponseBody body) {
        long now = System.currentTimeMillis();
        return new NetworkResponse(code, now, now, h, body, null);
    }
    static Options options(CachePolicy disk, CachePolicy net, NetworkHeaders h) {
        Extras.Builder e = new Extras.Builder();
        if (h != null) e.set(ImageRequestsKt.getHttpHeaders(Extras.Key.Companion), h);
        return new Options(PlatformContext.INSTANCE, Size.ORIGINAL, Scale.FIT, Precision.EXACT, null,
            FileSystem.SYSTEM, CachePolicy.ENABLED, disk, net, e.build());
    }
    static Options options() { return options(CachePolicy.ENABLED, CachePolicy.ENABLED, null); }
    static DiskCache disk(String name, long max) {
        return new DiskCache.Builder().directory(Path.get(new File(root, name))).maxSizeBytes(max).build();
    }
    static final AtomicInteger onlineCalls = new AtomicInteger();
    static String fetch(String url, Options o, NetworkClient c, DiskCache d, CacheStrategy s, ConcurrentRequestStrategy q) {
        ConnectivityChecker online = () -> { onlineCalls.incrementAndGet(); return true; };
        NetworkFetcher f = new NetworkFetcher(url, o, LazyKt.lazyOf(c), LazyKt.lazyOf(d), LazyKt.lazyOf(s),
            LazyKt.lazyOf(online), LazyKt.lazyOf(q));
        try {
            FetchResult r = (FetchResult) BuildersKt.runBlocking(EmptyCoroutineContext.INSTANCE,
                (Function2) (scope, cont) -> f.fetch((Continuation) cont));
            SourceFetchResult sr = (SourceFetchResult) r;
            String text = new String(sr.getSource().source().readByteArray(), StandardCharsets.UTF_8);
            sr.getSource().close();
            return sr.getDataSource() + " mime=" + sr.getMimeType() + " body='" + text + "'";
        } catch (Throwable t) {
            return "THROWS " + t.getClass().getSimpleName() + ": " + t.getMessage();
        }
    }
    static String fetch(String url, Client c, DiskCache d, CacheStrategy s) {
        return fetch(url, options(), c, d, s, ConcurrentRequestStrategy.UNCOORDINATED);
    }
    static void p(String s) { System.out.println(s); }
    static String sha(String s) throws Exception {
        StringBuilder b = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))) b.append(String.format("%02x", x));
        return b.toString();
    }
    static long used() { for (int i = 0; i < 3; i++) { System.gc(); try { Thread.sleep(30); } catch (Exception e) {} } Runtime r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory(); }

    static class CountingFs extends ForwardingFileSystem {
        final List<String> ops = Collections.synchronizedList(new ArrayList<>());
        CountingFs() { super(FileSystem.SYSTEM); }
        @Override public Path onPathParameter(Path path, String fn, String param) {
            String n = path.name(); if (n.length() > 20) n = "<hash>" + n.substring(64);
            ops.add(fn + "(" + n + ")"); return path;
        }
        @Override public okio.Sink appendingSink(Path file, boolean mustExist) {
            try {
                final okio.Sink real = super.appendingSink(file, mustExist);
                return new okio.ForwardingSink(real) {
                    @Override public void write(okio.Buffer source, long n) { try { ops.add("journalWrite(" + n + "B)"); super.write(source, n); } catch (java.io.IOException e) { throw new RuntimeException(e); } }
                    @Override public void flush() { try { ops.add("journalFlush"); super.flush(); } catch (java.io.IOException e) { throw new RuntimeException(e); } }
                };
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
    }

    public static void main(String[] a) throws Exception {
        root = new File(a[0]);
        CacheStrategy def = CacheStrategy.DEFAULT;
        CacheStrategy cc = new CacheControlCacheStrategy();
        ConcurrentRequestStrategy un = ConcurrentRequestStrategy.UNCOORDINATED;

        // E1 first launch size on the JVM
        File missing = new File(root, "e1");
        p("E1 missing dir maxSize=" + new DiskCache.Builder().directory(Path.get(missing)).build().getMaxSize());
        missing.mkdirs();
        p("E1 existing dir maxSize=" + new DiskCache.Builder().directory(Path.get(missing)).build().getMaxSize());

        // E2 one oversized entry empties the cache
        DiskCache d2 = disk("e2", 1000);
        for (int i = 0; i < 10; i++) { DiskCache.Editor e = d2.openEditor("k" + i); Files.write(e.getData().toFile().toPath(), new byte[80]); e.commit(); }
        p("E2 before size=" + d2.getSize());
        DiskCache.Editor big = d2.openEditor("big"); Files.write(big.getData().toFile().toPath(), new byte[2000]); big.commit();
        Thread.sleep(400);
        int left = 0; for (int i = 0; i < 10; i++) { DiskCache.Snapshot s = d2.openSnapshot("k" + i); if (s != null) { left++; s.close(); } }
        p("E2 after size=" + d2.getSize() + " smallEntriesLeft=" + left + " bigPresent=" + (d2.openSnapshot("big") != null));

        // E3 304 after a concurrent remove leaves an empty body on disk for good
        DiskCache d3 = disk("e3", 1_000_000);
        AtomicInteger n3 = new AtomicInteger();
        Client c3 = new Client(r -> {
            int n = n3.incrementAndGet();
            if (n == 1) return resp(200, headers("ETag", "\"v1\"", "Content-Type", "image/png"), new Body("IMAGE-BYTES", false));
            if (n == 2) d3.remove("http://x/e3.png");
            return resp(304, headers("ETag", "\"v1\""), new Body("", false));
        });
        for (int i = 0; i < 4; i++) p("E3 load " + (i + 1) + ": " + fetch("http://x/e3.png", c3, d3, cc) + " calls=" + c3.log.size());

        // E4 an unusable cache directory fails the load without any network call
        DiskCache d4 = new DiskCache.Builder().directory(Path.get("/proc/coil_exp/cache")).maxSizeBytes(1000).build();
        Client c4 = new Client(r -> resp(200, headers(), new Body("IMAGE", false)));
        p("E4 unusable directory: " + fetch("http://x/e4.png", c4, d4, def) + " calls=" + c4.log.size());

        // E5 Expires: -1 with the cache-control strategy
        DiskCache d5 = disk("e5", 1_000_000);
        Client c5 = new Client(r -> resp(200, headers("Cache-Control", "no-cache", "Pragma", "no-cache", "Expires", "-1"), new Body("IMAGE", false)));
        for (int i = 0; i < 3; i++) p("E5 load " + (i + 1) + ": " + fetch("http://x/e5.png", c5, d5, cc) + " calls=" + c5.log.size());

        // E6 a 404 is remembered after the server recovers (default strategy)
        DiskCache d6 = disk("e6", 1_000_000);
        AtomicInteger n6 = new AtomicInteger();
        Client c6 = new Client(r -> n6.incrementAndGet() == 1 ? resp(404, headers("Cache-Control", "no-store"), new Body("nope", false)) : resp(200, headers(), new Body("IMAGE", false)));
        for (int i = 0; i < 3; i++) p("E6 load " + (i + 1) + ": " + fetch("http://x/e6.png", c6, d6, def) + " calls=" + c6.log.size());

        // E7 a captive portal page is remembered (default strategy)
        DiskCache d7 = disk("e7", 1_000_000);
        AtomicInteger n7 = new AtomicInteger();
        Client c7 = new Client(r -> n7.incrementAndGet() == 1 ? resp(200, headers("Content-Type", "text/html", "Cache-Control", "no-store"), new Body("<html>log in", false)) : resp(200, headers(), new Body("IMAGE", false)));
        for (int i = 0; i < 2; i++) p("E7 load " + (i + 1) + ": " + fetch("http://x/e7.png", c7, d7, def) + " calls=" + c7.log.size());

        // E8 de-duplication without a disk cache
        for (int mode = 0; mode < 2; mode++) {
            DiskCache d8 = mode == 0 ? null : disk("e8", 1_000_000);
            Client c8 = new Client(r -> { try { Thread.sleep(250); } catch (Exception e) {} return resp(200, headers(), new Body("IMAGE", false)); });
            ConcurrentRequestStrategy dd = new DeDupeConcurrentRequestStrategy();
            ExecutorService ex = Executors.newFixedThreadPool(6);
            long t0 = System.nanoTime();
            List<java.util.concurrent.Future<String>> fs = new ArrayList<>();
            for (int i = 0; i < 6; i++) fs.add(ex.submit(() -> fetch("http://x/e8.png", options(), c8, d8, def, dd)));
            StringBuilder sb = new StringBuilder(); for (var f : fs) sb.append(f.get().split(" ")[0]).append(' ');
            ex.shutdown();
            p("E8 " + (mode == 0 ? "no disk cache" : "with disk cache") + ": calls=" + c8.log.size() + " maxParallel=" + c8.maxActive.get() + " ms=" + (System.nanoTime() - t0) / 1_000_000 + " " + sb);
        }
        {
            Client c8 = new Client(r -> { try { Thread.sleep(250); } catch (Exception e) {} throw new RuntimeException("connect failed"); });
            ConcurrentRequestStrategy dd = new DeDupeConcurrentRequestStrategy();
            ExecutorService ex = Executors.newFixedThreadPool(6);
            long t0 = System.nanoTime();
            List<java.util.concurrent.Future<String>> fs = new ArrayList<>();
            for (int i = 0; i < 6; i++) fs.add(ex.submit(() -> fetch("http://x/e8f.png", options(), c8, null, def, dd)));
            for (var f : fs) f.get();
            ex.shutdown();
            p("E8 failing host: calls=" + c8.log.size() + " maxParallel=" + c8.maxActive.get() + " ms=" + (System.nanoTime() - t0) / 1_000_000);
        }

        // E9 network policy disabled still calls the client
        Client c9 = new Client(r -> resp(200, headers(), new Body("FROM NETWORK", false)));
        p("E9 network disabled: " + fetch("http://x/e9.png", options(CachePolicy.ENABLED, CachePolicy.DISABLED, null), c9, disk("e9", 1_000_000), def, un) + " calls=" + c9.log.size() + " sent=" + c9.headers(0));

        // E10 clear() while a body is being written
        for (boolean once : new boolean[] {false, true}) {
            DiskCache d10 = disk("e10" + once, 1_000_000);
            Client c10 = new Client(r -> { Body b = new Body("IMAGE", once); if (d10.getSize() >= 0) b.midWrite = d10::clear; return resp(200, headers(), b); });
            p("E10 clear during write, readOnceBody=" + once + ": " + fetch("http://x/e10.png", c10, d10, def) + " calls=" + c10.log.size());
        }

        // E11 304 with a read-only disk policy
        DiskCache d11 = disk("e11", 1_000_000);
        Client c11 = new Client(r -> r.getHeaders().get("If-None-Match") != null
            ? resp(304, headers("ETag", "\"v1\""), new Body("", false))
            : resp(200, headers("ETag", "\"v1\""), new Body("IMAGE", false)));
        fetch("http://x/e11.png", c11, d11, cc);
        p("E11 read-only + 304: " + fetch("http://x/e11.png", options(CachePolicy.READ_ONLY, CachePolicy.ENABLED, null), c11, d11, cc, un) + " calls=" + c11.log.size() + " second=" + c11.headers(1) + " third=" + (c11.log.size() > 2 ? c11.headers(2) : "none"));

        // E13 corrupt journal
        File f13 = new File(root, "e13"); f13.mkdirs();
        StringBuilder j = new StringBuilder("libcore.io.DiskLruCache\n1\n3\n2\n\n");
        j.append("CLEAN ").append(sha("a")).append(" 100 5000\n");
        j.append("DIRTY ").append(sha("b")).append("\n");
        j.append("garbage\n");
        Files.writeString(new File(f13, "journal").toPath(), j.toString());
        DiskCache d13 = new DiskCache.Builder().directory(Path.get(f13)).maxSizeBytes(100_000).build();
        p("E13 size after corrupt journal=" + d13.getSize() + " snapshot(a)=" + d13.openSnapshot("a") + " size now=" + d13.getSize() + " editor(b)=" + d13.openEditor("b"));

        // E15 malformed metadata
        DiskCache d15 = disk("e15", 1_000_000);
        DiskCache.Editor e15 = d15.openEditor("http://x/e15.png");
        Files.writeString(e15.getMetadata().toFile().toPath(), "abc\ndef\n"); Files.writeString(e15.getData().toFile().toPath(), "IMAGE"); e15.commit();
        Client c15 = new Client(r -> resp(200, headers(), new Body("IMAGE", false)));
        p("E15 malformed metadata: " + fetch("http://x/e15.png", c15, d15, def) + " calls=" + c15.log.size());

        // E16 a cached failure plus 304
        DiskCache d16 = disk("e16", 1_000_000);
        Client c16 = new Client(r -> r.getHeaders().get("If-None-Match") != null
            ? resp(304, headers("ETag", "\"v1\""), new Body("", false))
            : resp(404, headers("ETag", "\"v1\"", "Cache-Control", "max-age=0"), new Body("not found page", false)));
        for (int i = 0; i < 2; i++) p("E16 cached 404 then 304, load " + (i + 1) + ": " + fetch("http://x/e16.png", c16, d16, cc));

        // E17 file system operations for one miss and one hit
        CountingFs cfs = new CountingFs();
        DiskCache d17 = new DiskCache.Builder().fileSystem(cfs).directory(Path.get(new File(root, "e17"))).maxSizeBytes(1_000_000).build();
        Client c17 = new Client(r -> resp(200, headers("Content-Type", "image/png"), new Body("IMAGE", false)));
        d17.getSize(); cfs.ops.clear(); onlineCalls.set(0);
        fetch("http://x/e17.png", c17, d17, def);
        p("E17 miss+store onlineCalls=" + onlineCalls.get() + " ops=" + cfs.ops.size() + " " + cfs.ops);
        cfs.ops.clear(); onlineCalls.set(0);
        fetch("http://x/e17.png", c17, d17, def);
        p("E17 hit onlineCalls=" + onlineCalls.get() + " ops=" + cfs.ops.size() + " " + cfs.ops);

        // E18 identity: headers are not part of the key
        DiskCache d18 = disk("e18", 1_000_000);
        Client c18 = new Client(r -> resp(200, headers("Vary", "Authorization", "Cache-Control", "private, max-age=60"), new Body("photo for " + r.getHeaders().get("Authorization"), false)));
        for (CacheStrategy s : new CacheStrategy[] {def, cc}) {
            String u = "http://x/me" + (s == def) + ".png";
            p("E18 user A: " + fetch(u, options(CachePolicy.ENABLED, CachePolicy.ENABLED, headers("Authorization", "A")), c18, d18, s, un));
            p("E18 user B: " + fetch(u, options(CachePolicy.ENABLED, CachePolicy.ENABLED, headers("Authorization", "B")), c18, d18, s, un));
        }

        // E19 second Cache-Control line is ignored
        DiskCache d19 = disk("e19", 1_000_000);
        Client c19 = new Client(r -> resp(200, headers("Cache-Control", "public", "Cache-Control", "no-store"), new Body("IMAGE", false)));
        fetch("http://x/e19.png", c19, d19, cc);
        DiskCache.Snapshot s19 = d19.openSnapshot("http://x/e19.png");
        p("E19 stored although a second line says no-store: " + (s19 != null)); if (s19 != null) s19.close();

        // E14 memory cache tiers
        MemoryCache mc = new MemoryCache.Builder().maxSizeBytes(1_000_000).build();
        MemoryCache.Key k = new MemoryCache.Key("k");
        ColorImage A = new ColorImage(1, 400, 400, 640_000, true), B = new ColorImage(2, 100, 100, 40_000, true);
        mc.set(k, new MemoryCache.Value(A)); mc.set(k, new MemoryCache.Value(B));
        p("E14 after storing 400x400 then 100x100 under one key: strong returns " + mc.get(k).getImage().getWidth() + "px, size=" + mc.getSize());
        mc.trimToSize(0);
        p("E14 after trimToSize(0): get=" + (mc.get(k) == null ? null : mc.get(k).getImage().getWidth() + "px") + " strong size=" + mc.getSize());
        mc.clear();
        p("E14 after clear() with both images still referenced: get=" + mc.get(k) + " (alive " + A.getWidth() + "," + B.getWidth() + ")");
        try { new MemoryCache.Builder().maxSizeBytes(0).build(); p("E14 maxSizeBytes(0) ok"); } catch (Throwable t) { p("E14 maxSizeBytes(0): " + t); }

        // E12 index cost
        for (int count : new int[] {5000, 12500}) {
            File f12 = new File(root, "e12_" + count); f12.mkdirs();
            StringBuilder jb = new StringBuilder("libcore.io.DiskLruCache\n1\n3\n2\n\n");
            for (int i = 0; i < count; i++) jb.append("CLEAN ").append(sha("u" + i)).append(" 500 20000\n");
            Files.writeString(new File(f12, "journal").toPath(), jb.toString());
            jb = null;
            DiskCache d12 = new DiskCache.Builder().directory(Path.get(f12)).maxSizeBytes(1L << 40).build();
            long m0 = used(); long t0 = System.nanoTime(); long sz = d12.getSize(); long t1 = System.nanoTime(); long m1 = used();
            p("E12 entries=" + count + " heapKB=" + (m1 - m0) / 1024 + " bytesPerEntry=" + (m1 - m0) / count + " initMs=" + (t1 - t0) / 1_000_000 + " size=" + sz);
        }
    }
}
