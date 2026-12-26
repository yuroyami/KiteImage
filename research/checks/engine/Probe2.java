import coil3.*;
import coil3.decode.*;
import coil3.fetch.*;
import coil3.intercept.Interceptor;
import coil3.memory.MemoryCache;
import coil3.request.*;
import kotlin.jvm.JvmClassMappingKt;
import kotlinx.coroutines.*;

public class Probe2 {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    static ImageLoader.Builder base() {
        return ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false)
            .memoryCache(new MemoryCache.Builder().maxSizeBytes(1_000_000L).build()).diskCache((coil3.disk.DiskCache) null);
    }
    public static void main(String[] a) throws Exception {
        var UriK = JvmClassMappingKt.getKotlinClass(coil3.Uri.class);
        Decoder.Factory dec = (r, o, il) -> cont -> new DecodeResult(new ColorImage(1, 5, 5, 100L, true), false);
        Fetcher.Factory<coil3.Uri> f = (d, o, il) -> "https".equals(d.getScheme()) ? cont -> new ImageFetchResult(new ColorImage(1, 5, 5, 100L, true), false, DataSource.NETWORK) : null;

        System.out.println("### A. enqueue on a JVM without a Main dispatcher, default configuration");
        ImageLoader la = base().components(new ComponentRegistry.Builder().add(f, UriK).build()).build();
        try {
            Disposable d = la.enqueue(new ImageRequest.Builder(CTX).data("https://e.com/a.jpg").build());
            Thread.sleep(200); System.out.println("   returned; completed=" + d.getJob().isCompleted() + " cancelled=" + d.getJob().isCancelled());
        } catch (Throwable t) { System.out.println("   enqueue threw " + t.getClass().getName() + ": " + String.valueOf(t.getMessage()).split("\n")[0]); }
        System.out.println("   execute: " + ImageLoaders.executeBlocking(la, new ImageRequest.Builder(CTX).data("https://e.com/a.jpg").build()).getClass().getSimpleName());

        System.out.println("### B. data uris");
        ImageLoader lb = base().components(new ComponentRegistry.Builder().add(dec).build()).build();
        for (String s : new String[]{"data:image/png;base64,iVBORw0KGgo=", "data:image/svg+xml,%3Csvg%20xmlns%3D%27http%3A%2F%2Fwww.w3.org%2F2000%2Fsvg%27%2F%3E", "data:image/svg+xml;utf8,<svg/>"}) {
            ImageResult r = ImageLoaders.executeBlocking(lb, new ImageRequest.Builder(CTX).data(s).build());
            System.out.println("   " + s.substring(0, Math.min(34, s.length())) + "  ->  " + (r instanceof ErrorResult e ? "ErrorResult " + e.getThrowable().getClass().getSimpleName() + ": " + e.getThrowable().getMessage().substring(0, 17) : "SuccessResult"));
        }

        System.out.println("### C. an interceptor that builds a new request instead of using newBuilder()");
        Extras.Key<String> key = new Extras.Key<>("key-default");
        Interceptor fresh = (chain, cont) -> chain.withRequest(new ImageRequest.Builder(CTX).data("https://e.com/new.jpg").size(chain.getRequest().getSizeResolver()).build()).proceed(cont);
        Interceptor derived = (chain, cont) -> chain.withRequest(chain.getRequest().newBuilder(CTX).data("https://e.com/new.jpg").build()).proceed(cont);
        for (Interceptor i : new Interceptor[]{fresh, derived}) {
            ImageLoader.Builder b = base().memoryCachePolicy(CachePolicy.DISABLED); b.getExtras().set(key, "from-loader");
            ImageLoader l = b.components(new ComponentRegistry.Builder().add(i).add(f, UriK).build()).build();
            ImageResult r = ImageLoaders.executeBlocking(l, new ImageRequest.Builder(CTX).data("https://e.com/old.jpg").build());
            System.out.println("   " + (i == fresh ? "ImageRequest.Builder(context)" : "request.newBuilder()          ") + " -> memoryCachePolicy=" + r.getRequest().getMemoryCachePolicy() + " extra=" + ExtrasKt.getExtra(r.getRequest(), key));
        }
        System.exit(0);
    }
}
