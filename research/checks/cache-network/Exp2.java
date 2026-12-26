import coil3.ColorImage;
import coil3.ComponentRegistry;
import coil3.Extras;
import coil3.ImageLoader;
import coil3.PlatformContext;
import coil3.decode.DecodeResult;
import coil3.decode.Decoder;
import coil3.disk.DiskCache;
import coil3.fetch.FetchResult;
import coil3.fetch.Fetcher;
import coil3.fetch.SourceFetchResult;
import coil3.memory.MemoryCache;
import coil3.network.*;
import coil3.network.cachecontrol.CacheControlCacheStrategy;
import coil3.request.*;
import coil3.size.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import kotlin.LazyKt;
import kotlin.Unit;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.jvm.JvmClassMappingKt;
import kotlin.jvm.functions.Function2;
import kotlinx.coroutines.BuildersKt;
import okio.BufferedSink;
import okio.FileSystem;
import okio.Okio;
import okio.Path;

@SuppressWarnings({"unchecked", "rawtypes"})
public class Exp2 {
    static final AtomicInteger calls = new AtomicInteger(), decodes = new AtomicInteger();
    static volatile long netDelay = 0, decodeDelay = 0;
    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { throw new RuntimeException(e); } }
    static void p(String s) { System.out.println(s); }
    static int pix(Object d) { return Integer.parseInt(d.toString().replaceAll("[^0-9]", "")); }

    static class Body implements NetworkResponseBody {
        final byte[] d; final long delay; boolean done;
        Body(String s, long delay) { d = s.getBytes(StandardCharsets.UTF_8); this.delay = delay; }
        public Object writeTo(BufferedSink sink, Continuation<? super Unit> c) { try { if (!done) { done = true; sleep(delay); sink.write(d); } } catch (java.io.IOException e) { throw new RuntimeException(e); } return Unit.INSTANCE; }
        public Object writeTo(FileSystem fs, Path path, Continuation<? super Unit> c) { try { BufferedSink s = Okio.buffer(fs.sink(path)); if (!done) { done = true; sleep(delay); s.write(d); } s.close(); } catch (java.io.IOException e) { throw new RuntimeException(e); } return Unit.INSTANCE; }
        public void close() {}
    }
    static NetworkHeaders headers(String... kv) { NetworkHeaders.Builder b = new NetworkHeaders.Builder(); for (int i = 0; i < kv.length; i += 2) b.add(kv[i], kv[i + 1]); return b.build(); }
    static class Client implements NetworkClient {
        final Function<NetworkRequest, NetworkResponse> h;
        Client(Function<NetworkRequest, NetworkResponse> h) { this.h = h; }
        public <T> Object executeRequest(NetworkRequest r, Function2<? super NetworkResponse, ? super Continuation<? super T>, ? extends Object> block, Continuation<? super T> c) {
            calls.incrementAndGet(); sleep(netDelay); return ((Function2) block).invoke(h.apply(r), c);
        }
    }
    static final Client OK = new Client(r -> new NetworkResponse(200, 0, 0, headers("Content-Type", "image/png"), new Body("IMAGE", 0), null));

    static ImageLoader loader(DiskCache d, ConcurrentRequestStrategy q) {
        NetworkFetcher.Factory nf = new NetworkFetcher.Factory(() -> OK, () -> CacheStrategy.DEFAULT, c -> () -> true, () -> q);
        Decoder.Factory df = (result, options, l) -> (Decoder) c -> {
            decodes.incrementAndGet(); sleep(decodeDelay);
            coil3.size.Size s = options.getSize();
            int w = pix(s.getWidth()), h = pix(s.getHeight());
            return new DecodeResult(new ColorImage(0, w, h, 4L * w * h, true), true);
        };
        ComponentRegistry reg = new ComponentRegistry.Builder().add((Fetcher.Factory) nf, JvmClassMappingKt.getKotlinClass(coil3.Uri.class)).add(df).build();
        return new ImageLoader.Builder(PlatformContext.INSTANCE).components(reg).diskCache(d)
            .memoryCache(new MemoryCache.Builder().maxSizeBytes(64L << 20).build()).build();
    }
    static ImageResult load(ImageLoader l, String url, int px, Precision pr, CachePolicy disk) {
        try {
            ImageRequest r = new ImageRequest.Builder(PlatformContext.INSTANCE).data(url).size(px, px).precision(pr).diskCachePolicy(disk).build();
            return (ImageResult) BuildersKt.runBlocking(EmptyCoroutineContext.INSTANCE, (Function2) (s, c) -> l.execute(r, (Continuation) c));
        } catch (InterruptedException e) { throw new RuntimeException(e); }
    }
    static void reset() { calls.set(0); decodes.set(0); }
    static DiskCache disk(File dir) { return new DiskCache.Builder().directory(Path.get(dir)).maxSizeBytes(10_000_000).build(); }
    static void put(DiskCache d, String k, String m, String v) throws Exception { DiskCache.Editor e = d.openEditor(k); Files.writeString(e.getMetadata().toFile().toPath(), m); Files.writeString(e.getData().toFile().toPath(), v); e.commit(); }
    static String get(DiskCache d, String k) throws Exception { DiskCache.Snapshot s = d.openSnapshot(k); if (s == null) return "null"; String r = Files.readString(s.getMetadata().toFile().toPath()) + "/" + Files.readString(s.getData().toFile().toPath()); s.close(); return r; }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]);

        // M1 two sizes of one image, all results kept referenced
        for (Precision pr : new Precision[] {Precision.EXACT, Precision.INEXACT}) {
            ImageLoader l = loader(disk(new File(root, "m1" + pr)), ConcurrentRequestStrategy.UNCOORDINATED);
            List<Object> keep = new ArrayList<>(); reset();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 10; i++) { ImageResult r = load(l, "http://x/a.png", i % 2 == 0 ? 100 : 200, pr, CachePolicy.ENABLED); keep.add(r); sb.append(((SuccessResult) r).getDataSource().name().charAt(0)); }
            p("M1 " + pr + ": 10 loads alternating 100px and 200px -> decodes=" + decodes + " network=" + calls + " sources=" + sb + " keptAlive=" + keep.size() + " cacheBytes=" + l.getMemoryCache().getSize());
        }

        // M2 eight identical requests at the same time
        for (int mode = 0; mode < 2; mode++) {
            ImageLoader l = loader(disk(new File(root, "m2" + mode)), mode == 0 ? ConcurrentRequestStrategy.UNCOORDINATED : new DeDupeConcurrentRequestStrategy());
            netDelay = 200; decodeDelay = 100; reset();
            ExecutorService ex = Executors.newFixedThreadPool(8);
            List<java.util.concurrent.Future<ImageResult>> fs = new ArrayList<>();
            for (int i = 0; i < 8; i++) fs.add(ex.submit(() -> load(l, "http://x/b.png", 100, Precision.EXACT, CachePolicy.ENABLED)));
            for (var f : fs) f.get();
            ex.shutdown();
            p("M2 " + (mode == 0 ? "default" : "DeDupe") + ": 8 identical concurrent loads -> network=" + calls + " decodes=" + decodes);
            netDelay = 0; decodeDelay = 0;
        }

        // M3 reading while the entry is being refreshed
        {
            DiskCache d = disk(new File(root, "m3")); reset();
            ImageLoader l = loader(d, ConcurrentRequestStrategy.UNCOORDINATED);
            load(l, "http://x/c.png", 100, Precision.EXACT, CachePolicy.ENABLED);
            netDelay = 0;
            DiskCache.Editor busy = d.openEditor("http://x/c.png"); // the state while a refresh writes its body
            ImageResult r = load(l, "http://x/c.png", 50, Precision.EXACT, CachePolicy.ENABLED);
            p("M3 old copy on disk, refresh in progress: second load comes from " + ((SuccessResult) r).getDataSource() + ", network calls=" + calls);
            busy.abort();
        }

        // M4 the process dies while an existing entry is being rewritten
        {
            File dir = new File(root, "m4"); DiskCache d = disk(dir);
            put(d, "k", "m1", "old good body");
            DiskCache.Editor e = d.openEditor("k"); e.getMetadata();
            DiskCache next = disk(dir); // what the next process start sees
            p("M4 after a crash during a rewrite: " + get(next, "k") + ", files=" + dir.list().length + " " + Arrays.toString(Arrays.stream(dir.list()).map(s -> s.length() > 20 ? "<hash>" + s.substring(64) : s).toArray()));
        }

        // M5 two instances on one directory, as two processes would have
        {
            File dir = new File(root, "m5"); DiskCache A = disk(dir), B = disk(dir);
            A.getSize(); B.getSize();
            put(A, "a", "A-meta", "A-body");
            p("M5 B sees what A stored after B opened: " + get(B, "a"));
            DiskCache.Editor ea = A.openEditor("k"), eb = B.openEditor("k");
            Files.writeString(ea.getMetadata().toFile().toPath(), "A-meta"); Files.writeString(ea.getData().toFile().toPath(), "A-body");
            Files.writeString(eb.getMetadata().toFile().toPath(), "B-meta");
            ea.commit();
            p("M5 both write key k, A commits: A reads " + get(A, "k"));
            try { eb.commit(); } catch (Throwable t) { p("M5 B commit: " + t); }
            put(B, "b", "B-meta", "B-body");
            for (int i = 0; i < 2100; i++) { DiskCache.Snapshot s = B.openSnapshot("b"); s.close(); }
            sleep(500);
            DiskCache C = disk(dir);
            p("M5 after B rewrote the journal, a restart sees a=" + get(C, "a") + " b=" + get(C, "b") + " size=" + C.getSize() + " bytesOnDisk=" + Arrays.stream(dir.listFiles()).filter(f -> f.getName().length() > 60).mapToLong(File::length).sum());
        }

        // M6 journal lost, files stay
        {
            File dir = new File(root, "m6"); DiskCache d = disk(dir);
            for (int i = 0; i < 5; i++) put(d, "k" + i, "m", "x".repeat(1000));
            d.shutdown(); new File(dir, "journal").delete();
            DiskCache n = disk(dir);
            p("M6 journal missing at start: size=" + n.getSize() + " bytesOnDisk=" + Arrays.stream(dir.listFiles()).mapToLong(File::length).sum());
        }

        // M7 clear() keeps no weak entry, repeated: evicted but referenced image is found again and stays weak
        {
            MemoryCache mc = new MemoryCache.Builder().maxSizeBytes(100).build();
            ColorImage x = new ColorImage(1, 5, 5, 100, true), y = new ColorImage(2, 5, 5, 100, true);
            MemoryCache.Key kx = new MemoryCache.Key("x"), ky = new MemoryCache.Key("y");
            mc.set(kx, new MemoryCache.Value(x)); mc.set(ky, new MemoryCache.Value(y));
            for (int i = 0; i < 5; i++) mc.get(kx);
            boolean found = mc.get(kx) != null; x = null; System.gc(); sleep(50); System.gc();
            p("M7 x evicted by y, then read 6 times (found=" + found + "); after its last user is gone: " + (mc.get(kx) == null ? "lost" : "kept"));
        }

        // M8 upper case scheme and fragment
        {
            ImageLoader l = loader(disk(new File(root, "m8")), ConcurrentRequestStrategy.UNCOORDINATED); reset();
            ImageResult r = load(l, "HTTPS://x/a.png", 10, Precision.EXACT, CachePolicy.ENABLED);
            p("M8 HTTPS:// -> " + (r instanceof ErrorResult e ? e.getThrowable().toString() : r.toString()));
            load(l, "http://x/a.png#1", 10, Precision.EXACT, CachePolicy.ENABLED); load(l, "http://x/a.png#2", 10, Precision.EXACT, CachePolicy.ENABLED);
            p("M8 same URL with two fragments -> network=" + calls);
        }

        // M9 date formats
        {
            for (String date : new String[] {"Sun, 06 Nov 1994 08:49:37 GMT", "Sunday, 06-Nov-94 08:49:37 GMT", "Sun Nov  6 08:49:37 1994", "-1", "Sun, 06 Nov 1994 08:49:37 UTC", ""}) {
                NetworkResponse resp = new NetworkResponse(200, 0, 0, headers("Date", date, "Cache-Control", "max-age=1"), null, null);
                String out;
                try {
                    Object rr = BuildersKt.runBlocking(EmptyCoroutineContext.INSTANCE, (Function2) (s, c) -> new CacheControlCacheStrategy().read(resp, new NetworkRequest("http://x", "GET", NetworkHeaders.EMPTY, null, Extras.EMPTY), null, (Continuation) c));
                    out = "ok";
                } catch (Throwable t) { out = "THROWS " + t.getClass().getSimpleName(); }
                p("M9 Date '" + date + "' -> " + out);
            }
        }
    }
}
