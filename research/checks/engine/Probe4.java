import coil3.*;
import coil3.decode.*;
import coil3.fetch.*;
import coil3.memory.MemoryCache;
import coil3.request.*;
import coil3.size.Size;
import coil3.transform.Transformation;
import kotlin.coroutines.Continuation;
import kotlin.jvm.JvmClassMappingKt;

public class Probe4 {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    static final class T extends Transformation {
        final String k; T(String k) { this.k = k; }
        @Override public String getCacheKey() { return k; }
        @Override public Object transform(org.jetbrains.skia.Bitmap b, Size s, Continuation<? super org.jetbrains.skia.Bitmap> c) { return b; }
    }
    static ImageRequest.Builder rq() { return ImageRequestsKt.allowConversionToBitmap(new ImageRequest.Builder(CTX).data("https://e.com/a.jpg").size(100, 100), false); }
    public static void main(String[] a) throws Exception {
        var UriK = JvmClassMappingKt.getKotlinClass(coil3.Uri.class);
        int[] fetches = {0};
        Fetcher.Factory<coil3.Uri> f = (d, o, il) -> "https".equals(d.getScheme()) ? cont -> { fetches[0]++; return new ImageFetchResult(new ColorImage(1, 100, 100, 100L, true), false, DataSource.NETWORK); } : null;
        ImageLoader l = ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false)
            .memoryCache(new MemoryCache.Builder().maxSizeBytes(1_000_000L).build()).diskCache((coil3.disk.DiskCache) null)
            .components(new ComponentRegistry.Builder().add(f, UriK).build()).build();
        MemoryCache.Key none = null;
        ImageRequest good1 = ImageRequestsKt.transformations(rq(), new T("circle")).build();
        ImageRequest good2 = ImageRequestsKt.transformations(rq(), new T("blur")).build();
        ImageRequest bad1 = ImageRequestsKt.transformations(rq(), new T("circle")).memoryCacheKey(none).build();
        ImageRequest bad2 = ImageRequestsKt.transformations(rq(), new T("blur")).memoryCacheKey(none).build();
        ImageRequest map1 = ImageRequestsKt.transformations(rq(), new T("circle")).memoryCacheKeyExtras(java.util.Map.of("user", "7")).build();
        for (Object[] p : new Object[][]{{"transformations(circle)", good1}, {"transformations(blur)", good2},
              {"transformations(circle).memoryCacheKey(null as Key?)", bad1}, {"transformations(blur).memoryCacheKey(null as Key?)", bad2},
              {"transformations(circle).memoryCacheKeyExtras(map)", map1}}) {
            int before = fetches[0];
            SuccessResult r = (SuccessResult) ImageLoaders.executeBlocking(l, (ImageRequest) p[1]);
            System.out.printf("%-54s key extras=%-55s source=%s fetches=%d%n", p[0], r.getMemoryCacheKey().getExtras(), r.getDataSource(), fetches[0] - before);
        }
        System.exit(0);
    }
}
