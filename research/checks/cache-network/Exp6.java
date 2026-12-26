import coil3.ImageLoader;
import coil3.PlatformContext;
import coil3.disk.DiskCache;
import coil3.network.*;
import coil3.network.cachecontrol.CacheControlCacheStrategy;
import coil3.request.CachePolicy;
import coil3.size.Precision;
import java.io.File;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import okhttp3.OkHttpClient;
import okio.*;

public class Exp6 {
    static final AtomicBoolean failOnce = new AtomicBoolean();
    static class FlakyFs extends ForwardingFileSystem {
        FlakyFs() { super(FileSystem.SYSTEM); }
        @Override public Sink appendingSink(Path file, boolean mustExist) {
            try {
                Sink real = super.appendingSink(file, mustExist);
                return new ForwardingSink(real) {
                    @Override public void write(okio.Buffer s, long n) {
                        if (failOnce.compareAndSet(true, false)) Exp6.<RuntimeException>sneaky(new java.io.IOException("No space left on device"));
                        try { super.write(s, n); } catch (java.io.IOException e) { Exp6.<RuntimeException>sneaky(e); }
                    }
                };
            } catch (java.io.IOException e) { throw new RuntimeException(e); }
        }
    }
    @SuppressWarnings("unchecked") static <T extends Throwable> void sneaky(Throwable t) throws T { throw (T) t; }
    static boolean put(DiskCache d, String k) throws Exception { DiskCache.Editor e = d.openEditor(k); if (e == null) return false; Files.writeString(e.getMetadata().toFile().toPath(), "m"); Files.writeString(e.getData().toFile().toPath(), "body"); e.commit(); return true; }

    public static void main(String[] a) throws Exception {
        File root = new File(a[0]);
        // J1 one failing journal write
        DiskCache d = new DiskCache.Builder().fileSystem(new FlakyFs()).directory(Path.get(new File(root, "j1"))).maxSizeBytes(1_000_000).build();
        System.out.println("J1 before: stored=" + put(d, "first"));
        failOnce.set(true);
        boolean during = put(d, "second"); int ok = 0;
        for (int i = 0; i < 500; i++) if (put(d, "n" + i)) ok++;
        System.out.println("J1 after one failed journal write: second stored=" + during + ", then stored " + ok + " of 500 new entries");
        int reads = 0; while (reads < 5000) { DiskCache.Snapshot s = d.openSnapshot("first"); s.close(); reads++; if (reads % 100 == 0) { Thread.sleep(5); if (put(d, "probe" + reads)) break; } }
        System.out.println("J1 storing works again after " + reads + " further cache hits");

        // J2 two requests revalidate one expired image at the same time
        for (int round = 0; round < 2; round++) {
            DiskCache d2 = Exp.disk("j2" + round, 1_000_000);
            CyclicBarrier both = new CyclicBarrier(2); int r0 = round;
            Exp.Client c = new Exp.Client(r -> {
                if (r.getHeaders().get("If-None-Match") != null) { if (r0 == 1) try { both.await(2, TimeUnit.SECONDS); } catch (Exception e) {} return Exp.resp(304, Exp.headers("ETag", "\"v1\""), new Exp.Body("", false)); }
                return Exp.resp(200, Exp.headers("ETag", "\"v1\"", "Content-Type", "image/png"), new Exp.Body("IMAGE", false));
            });
            CacheStrategy cc = new CacheControlCacheStrategy();
            Exp.fetch("http://x/j2.png", c, d2, cc); c.log.clear();
            ExecutorService ex = Executors.newFixedThreadPool(2);
            List<java.util.concurrent.Future<String>> fs = new ArrayList<>();
            for (int i = 0; i < round + 1; i++) fs.add(ex.submit(() -> Exp.fetch("http://x/j2.png", c, d2, cc)));
            StringBuilder sb = new StringBuilder(); for (var f : fs) sb.append(f.get()).append("; ");
            ex.shutdown();
            long full = c.log.stream().filter(r -> r.getHeaders().get("If-None-Match") == null).count();
            System.out.println("J2 " + (round + 1) + " request(s) revalidating: conditional=" + (c.log.size() - full) + " full downloads=" + full + " " + sb);
        }

        // J3 shutting down one loader empties the memory cache of its sibling
        ImageLoader l1 = Exp2.loader(null, ConcurrentRequestStrategy.UNCOORDINATED), l2 = l1.newBuilder().build();
        Exp2.load(l1, "http://x/s.png", 100, Precision.EXACT, CachePolicy.ENABLED);
        long before = l1.getMemoryCache().getSize(); l2.shutdown();
        System.out.println("J3 memory cache of loader 1: " + before + " bytes, after shutdown() of a loader made with newBuilder(): " + l1.getMemoryCache().getSize());

        // J4 network disabled with OkHttp
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger hits = new AtomicInteger();
        srv.createContext("/", x -> { hits.incrementAndGet(); x.sendResponseHeaders(200, 5); x.getResponseBody().write("IMAGE".getBytes()); x.close(); });
        srv.start();
        OkHttpClient ok2 = new OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).build();
        NetworkClient nc = coil3.network.okhttp.OkHttpNetworkFetcher.asNetworkClient(ok2);
        String u = "http://127.0.0.1:" + srv.getAddress().getPort() + "/i.png";
        System.out.println("J4 network disabled, OkHttp: " + Exp.fetch(u, Exp.options(CachePolicy.ENABLED, CachePolicy.DISABLED, null), nc, Exp.disk("j4", 1000), CacheStrategy.DEFAULT, ConcurrentRequestStrategy.UNCOORDINATED) + ", server hits=" + hits);
        srv.stop(0);
        System.exit(0);
    }
}
