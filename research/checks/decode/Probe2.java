import coil3.*; import coil3.decode.DecodeUtils; import coil3.gif.internal.FrameDelayRewritingSource; import coil3.request.*; import coil3.size.*;
import java.nio.file.Files; import java.nio.file.Path; import java.util.*;
public class Probe2 {
    static final java.lang.reflect.Method DST = Arrays.stream(DecodeUtils.class.getMethods()).filter(m -> m.getName().startsWith("computeDstSize")).findFirst().get();
    public static void main(String[] a) throws Exception {
        System.out.println("== A real DecodeUtils, Size(1080, Undefined), maxBitmapSize 4096x4096, INEXACT");
        coil3.size.Size max = SizeKt.Size(4096, 4096), target = SizeKt.Size(1080, Dimension.Undefined.INSTANCE);
        for (int[] s : new int[][]{{4032, 3024}, {8064, 6048}, {9052, 4965}, {3024, 4032}}) for (Scale sc : new Scale[]{Scale.FILL, Scale.FIT}) {
            long d = (long) DST.invoke(null, s[0], s[1], target, sc, max); int dw = (int) (d >> 32), dh = (int) d;
            int n = DecodeUtils.calculateInSampleSize(s[0], s[1], dw, dh, sc);
            double m = Math.min(1.0, DecodeUtils.computeSizeMultiplier(s[0] / (double) n, s[1] / (double) n, (double) dw, (double) dh, sc, max));
            System.out.printf("   %dx%d %s: dst=%d,%d inSampleSize=%d decoded %dx%d = %.1f MB, final about %dx%d = %.1f MB%n", s[0], s[1], sc, dw, dh, n, s[0] / n, s[1] / n, 4.0 * (s[0] / n) * (s[1] / n) / 1048576, Math.round(m * s[0] / n), Math.round(m * s[1] / n), 4.0 * m * s[0] / n * m * s[1] / n / 1048576);
        }
        System.out.println("== B real FrameDelayRewritingSource: zero delay marker at each offset");
        List<Integer> missed = new ArrayList<>();
        for (int off = 8000; off < 8400; off++) {
            byte[] f = new byte[20000]; Arrays.fill(f, (byte) 0x55);
            byte[] gce = {0x00, 0x21, (byte) 0xF9, 0x04, 0x04, 0x00, 0x00, 0x00, 0x00}; System.arraycopy(gce, 0, f, off, 9);
            byte[] o = okio.Okio.buffer(new FrameDelayRewritingSource(new okio.Buffer().write(f))).readByteArray();
            if (o.length != f.length || o[off + 5] != 10) missed.add(off);
        }
        System.out.println("   offsets where a delay of 0 was left unchanged: " + missed);
        System.out.println("== C orientation and CMYK off Android");
        ImageLoader l = ImageLoadersKt.serviceLoaderEnabled(new ImageLoader.Builder(PlatformContext.INSTANCE), false).build();
        for (String f : new String[]{"o6.jpg", "o6.webp", "cmyk.jpg"}) {
            ImageResult r = ImageLoaders.executeBlocking(l, new ImageRequest.Builder(PlatformContext.INSTANCE).data(Files.readAllBytes(Path.of(a[0], f))).build());
            if (r instanceof SuccessResult) { org.jetbrains.skia.Bitmap b = ((BitmapImage) r.getImage()).getBitmap(); System.out.printf("   %s: %dx%d pixel %08X%n", f, b.getWidth(), b.getHeight(), b.getColor(5, 5)); }
            else System.out.println("   " + f + ": " + ((ErrorResult) r).getThrowable());
        }
        System.exit(0);
    }
}
