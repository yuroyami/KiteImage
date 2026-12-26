import coil3.disk.DiskCache;
import coil3.network.*;
import okio.Path;
public class Exp5 {
    public static void main(String[] a) throws Exception {
        DiskCache d = new DiskCache.Builder().directory(Path.get(a[0])).maxSizeBytes(1_000_000).build();
        Exp.Client c = new Exp.Client(r -> Exp.resp(200, Exp.headers("Content-Type", "image/png"), new Exp.Body("IMAGE", false)));
        for (int i = 0; i < 2; i++)
            System.out.println("U " + a[1] + " load " + i + ": " + Exp.fetch("http://x/" + a[1] + ".png", c, d, CacheStrategy.DEFAULT) + " calls=" + c.log.size());
    }
}
