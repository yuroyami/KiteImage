import coil3.Extras;
import coil3.network.*;
import coil3.network.cachecontrol.CacheControlCacheStrategy;
import java.util.*;
import kotlin.coroutines.Continuation;
import kotlin.coroutines.EmptyCoroutineContext;
import kotlin.jvm.functions.Function2;
import kotlinx.coroutines.BuildersKt;

@SuppressWarnings({"unchecked", "rawtypes"})
public class Exp4 {
    static final long NOW = 1_750_000_000_000L;
    static NetworkHeaders headers(String... kv) { NetworkHeaders.Builder b = new NetworkHeaders.Builder(); for (int i = 0; i < kv.length; i += 2) b.add(kv[i], kv[i + 1]); return b.build(); }
    static CacheControlCacheStrategy at(long millis) { return new CacheControlCacheStrategy(() -> kotlin.time.Instant.Companion.fromEpochMilliseconds(millis)); }
    static String read(long ageMs, NetworkHeaders req, String... h) {
        NetworkResponse r = new NetworkResponse(200, NOW, NOW, headers(h), null, null);
        try {
            CacheStrategy.ReadResult x = (CacheStrategy.ReadResult) BuildersKt.runBlocking(EmptyCoroutineContext.INSTANCE,
                (Function2) (s, c) -> at(NOW + ageMs).read(r, new NetworkRequest("http://x", "GET", req, null, Extras.EMPTY), null, (Continuation) c));
            return x.getResponse() != null ? "serve from disk" : "network " + x.getRequest().getHeaders().asMap();
        } catch (Throwable t) { return "THROWS " + t.getClass().getSimpleName(); }
    }
    static String write(String... h) {
        NetworkResponse r = new NetworkResponse(200, NOW, NOW, headers(h), null, null);
        try {
            CacheStrategy.WriteResult x = (CacheStrategy.WriteResult) BuildersKt.runBlocking(EmptyCoroutineContext.INSTANCE,
                (Function2) (s, c) -> at(NOW).write(null, new NetworkRequest("http://x", "GET", NetworkHeaders.EMPTY, null, Extras.EMPTY), r, null, (Continuation) c));
            return x.getResponse() != null ? "store" : "do not store";
        } catch (Throwable t) { return "THROWS " + t.getClass().getSimpleName(); }
    }
    static void p(String s) { System.out.println(s); }
    public static void main(String[] a) throws Exception {
        NetworkHeaders none = NetworkHeaders.EMPTY; long s = 1000, day = 86_400_000L;
        p("H1 ETag only, 1 s old: " + read(s, none, "ETag", "\"v\""));
        p("H2 Last-Modified a year ago, no freshness, 1 s old: " + read(s, none, "Last-Modified", "Sat, 15 Jun 2024 10:00:00 GMT"));
        p("H3 no cache headers at all, 1 s old: " + read(s, none, "Content-Type", "image/png"));
        p("H4 max-age=60, stale-while-revalidate=86400, 61 s old: " + read(61 * s, none, "Cache-Control", "max-age=60, stale-while-revalidate=86400", "ETag", "\"v\""));
        p("H5 max-age=60, immutable, 30 s old: " + read(30 * s, none, "Cache-Control", "max-age=60, immutable", "ETag", "\"v\""));
        p("H6 max-age=31536000, request no-cache: " + read(s, headers("Cache-Control", "no-cache"), "Cache-Control", "max-age=31536000", "ETag", "\"v\""));
        p("H7 max-age=31536000, request max-age=0: " + read(s, headers("Cache-Control", "max-age=0"), "Cache-Control", "max-age=31536000", "ETag", "\"v\""));
        p("H8 max-age=60, a day old, offline header: " + read(day, headers("Cache-Control", "only-if-cached, max-stale=2147483647"), "Cache-Control", "max-age=60"));
        p("H9 the same with must-revalidate: " + read(day, headers("Cache-Control", "only-if-cached, max-stale=2147483647"), "Cache-Control", "max-age=60, must-revalidate"));
        p("H10 the same with response no-cache: " + read(day, headers("Cache-Control", "only-if-cached, max-stale=2147483647"), "Cache-Control", "no-cache"));
        p("H11 must-revalidate, stale, no request directive: " + read(day, none, "Cache-Control", "max-age=60, must-revalidate"));
        p("H12 Age: 100 and max-age=60: " + read(0, none, "Cache-Control", "max-age=60", "Age", "100", "ETag", "\"v\""));
        p("H13 Vary: * with max-age: write=" + write("Vary", "*", "Cache-Control", "max-age=60") + ", read=" + read(s, none, "Vary", "*", "Cache-Control", "max-age=60"));
        p("H14 unterminated quote in Cache-Control: write=" + write("Cache-Control", "private=\"set-cookie, max-age=60"));
        p("H15 s-maxage=0, max-age=60, 1 s old (private cache must ignore s-maxage): " + read(s, none, "Cache-Control", "s-maxage=0, max-age=60"));
        p("H16 second Cache-Control line says max-age=0: " + read(s, none, "Cache-Control", "max-age=60", "Cache-Control", "no-cache"));
    }
}
