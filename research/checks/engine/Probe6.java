import coil3.*;
import coil3.fetch.*;
import coil3.intercept.Interceptor;
import coil3.memory.MemoryCache;
import coil3.request.*;
import java.util.concurrent.*;
import java.util.concurrent.CancellationException;
import kotlin.ResultKt;
import kotlin.coroutines.*;
import kotlin.jvm.JvmClassMappingKt;
import kotlinx.coroutines.*;

/** Is the request's own job still active when a foreign CancellationException reaches the loader? */
public class Probe6 {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] a) throws Exception {
        var UriK = JvmClassMappingKt.getKotlinClass(coil3.Uri.class);
        ExecutorService main = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; });
        // Stands where the loader's own catch block would stand: outside of every user interceptor.
        Interceptor outer = (chain, cont) -> chain.proceed((Continuation) new Continuation<ImageResult>() {
            public CoroutineContext getContext() { return cont.getContext(); }
            public void resumeWith(Object r) {
                try { ResultKt.throwOnFailure(r); System.out.println("      outer: completed normally"); }
                catch (Throwable t) { System.out.println("      outer: " + t.getClass().getSimpleName() + "; own job active=" + JobKt.getJob(cont.getContext()).isActive()); }
                ((Continuation) cont).resumeWith(r);
            }
        });
        Interceptor timeout = (chain, cont) -> TimeoutKt.withTimeout(120L, (sc, c2) -> chain.proceed((Continuation) c2), (Continuation) cont);
        CompletableDeferred<Object> shared = CompletableDeferredKt.CompletableDeferred(null);
        Fetcher.Factory<coil3.Uri> slow = (d, o, il) -> cont -> DelayKt.delay(60_000L, (Continuation) cont);
        Fetcher.Factory<coil3.Uri> waits = (d, o, il) -> cont -> shared.await((Continuation) cont);
        record Case(String name, Interceptor inner, Fetcher.Factory<coil3.Uri> f, Runnable during) {}
        Disposable[] cur = {null};
        for (Case c : new Case[]{
                new Case("withTimeout in an interceptor expires", timeout, slow, () -> {}),
                new Case("fetcher awaits a shared job that somebody else cancels", null, waits, () -> shared.cancel(new CancellationException("shared job cancelled"))),
                new Case("the request itself is disposed", null, slow, () -> cur[0].dispose())}) {
            ComponentRegistry.Builder b = new ComponentRegistry.Builder().add(outer);
            if (c.inner != null) b.add(c.inner);
            ImageLoader l = ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(CTX), false).memoryCache((MemoryCache) null).diskCache((coil3.disk.DiskCache) null)
                .mainCoroutineContext(ExecutorsKt.from((Executor) main)).components(b.add(c.f, UriK).build()).build();
            System.out.println("   " + c.name);
            cur[0] = l.enqueue(new ImageRequest.Builder(CTX).data("https://e.com/a.jpg").build());
            Thread.sleep(60); c.during.run(); Thread.sleep(250);
        }
        System.exit(0);
    }
}
