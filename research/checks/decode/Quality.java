import coil3.*; import coil3.request.*; import coil3.size.*;
import java.nio.file.Files; import java.nio.file.Path;
import org.jetbrains.skia.*;
public class Quality { static final boolean STRICT = Boolean.getBoolean("strict");
    static void save(Bitmap b, String p) throws Exception { Files.write(Path.of(p), org.jetbrains.skia.Image.Companion.makeFromBitmap(b).encodeToData(EncodedImageFormat.PNG, 100, 0).getBytes()); }
    public static void main(String[] a) throws Exception {
        byte[] d = Files.readAllBytes(Path.of(a[0])); int w = Integer.parseInt(a[2]), h = Integer.parseInt(a[3]);
        ImageLoader l = new ImageLoader.Builder(PlatformContext.INSTANCE).build();
        ImageResult r = ImageLoaders.executeBlocking(l, new ImageRequest.Builder(PlatformContext.INSTANCE).data(d).size(w, h).precision(Precision.INEXACT).build());
        Bitmap q = ((BitmapImage) r.getImage()).getBitmap(); save(q, a[1] + "/coil.png");
        org.jetbrains.skia.Image im = org.jetbrains.skia.Image.Companion.makeFromEncoded(d);
        Bitmap f = new Bitmap(); f.allocN32Pixels(im.getWidth(), im.getHeight(), false);
        new org.jetbrains.skia.Canvas(f, new SurfaceProps()).drawImage(im, 0f, 0f); f.setImmutable();
        org.jetbrains.skia.Image ras = org.jetbrains.skia.Image.Companion.makeFromBitmap(f);
        Object[][] ms = {{"linear", SamplingMode.Companion.getLINEAR()}, {"mipmap", new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)}, {"mitchell", SamplingMode.Companion.getMITCHELL()}};
        for (Object[] m : ms) { Bitmap o = new Bitmap(); o.allocN32Pixels(q.getWidth(), q.getHeight(), false);
            new org.jetbrains.skia.Canvas(o, new SurfaceProps()).drawImageRect(ras, Rect.Companion.makeWH(ras.getWidth(), ras.getHeight()), Rect.Companion.makeWH(o.getWidth(), o.getHeight()), (SamplingMode) m[1], null, STRICT);
            save(o, a[1] + "/" + m[0] + ".png"); }
        System.out.println("LINEAR=" + SamplingMode.Companion.getLINEAR() + " DEFAULT=" + SamplingMode.Companion.getDEFAULT() + " output " + q.getWidth() + "x" + q.getHeight());
        System.exit(0);
    }
}
