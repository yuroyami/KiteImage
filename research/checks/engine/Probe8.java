import coil3.*;
import coil3.decode.*;
import coil3.fetch.*;
import coil3.intercept.Interceptor;
import coil3.memory.MemoryCache;
import coil3.request.*;
import java.util.*;

/** The documented "Transforming Requests" recipe, reduced to what works with coil3.Uri. */
public class Probe8 {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    public static void main(String[] a) throws Exception {
        for (String s : new String[]{
            "https://e.com/i.jpg", "https://e.com/i.jpg?sig=x%2By", "https://e.com/a%20b.jpg", "https://e.com/track%231.jpg", "https://e.com/50%25.jpg", "https://e.com/a%2Fb.jpg" }) {
            Uri u = UriKt.toUri(s);
            System.out.println(s + "  ->  " + u.newBuilder().query("width=100&height=50").build());
        }
        // Does a size in the address prevent the reuse of a larger cached image?
        List<String> fetched = Collections.synchronizedList(new ArrayList<>());
        Fetcher.Factory<Uri> f = (d, o, il) -> c -> { fetched.add(d.toString()); return new ImageFetchResult(new ColorImage(1, 400, 400, 100L, true), true, DataSource.NETWORK); };
        for (boolean rewrite : new boolean[]{false, true}) {
            fetched.clear();
            Interceptor i = (chain, c) -> {
                if (!rewrite) return chain.proceed(c);
                var sz = chain.getSize();
                Uri u = UriKt.toUri((String) chain.getRequest().getData()).newBuilder().query("size=" + sz).build();
                return chain.withRequest(chain.getRequest().newBuilder().data(u).build()).proceed(c);
            };
            MemoryCache mc = new MemoryCache.Builder().maxSizeBytes(1_000_000L).build();
            ImageLoader l = ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false).memoryCache(mc).diskCache((coil3.disk.DiskCache) null)
                .precision(coil3.size.Precision.INEXACT)
                .coroutineContext(kotlin.coroutines.EmptyCoroutineContext.INSTANCE)
                .components(new ComponentRegistry.Builder().add(i).add(f, kotlin.jvm.internal.Reflection.getOrCreateKotlinClass(Uri.class)).build()).build();
            for (int px : new int[]{400, 300, 200, 100})
                ImageLoaders.executeBlocking(l, new ImageRequest.Builder(CTX).data("https://e.com/i.jpg").size(px).build());
            System.out.println("size written into the address=" + rewrite + "  fetches for 400, 300, 200, 100 px: " + fetched.size() + "  entries in the memory cache: " + mc.getKeys().size());
        }
        System.exit(0);
    }
}
