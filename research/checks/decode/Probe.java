import coil3.*;
import coil3.decode.*;
import coil3.fetch.SourceFetchResult;
import coil3.request.*;
import coil3.size.*;
import coil3.svg.SvgDecoder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import kotlin.coroutines.Continuation;
import org.jetbrains.skia.*;

public class Probe {
    static final PlatformContext CTX = PlatformContext.INSTANCE;
    static String IMG, ASSETS, OUT;
    static ImageLoader loader;

    static String hex(int c) { return String.format("%08X", c); }
    static byte[] read(String p) throws Exception { return Files.readAllBytes(Path.of(p)); }

    static ImageResult load(Object data, coil3.size.Size size) {
        ImageRequest.Builder b = new ImageRequest.Builder(CTX).data(data).size(size).precision(Precision.INEXACT);
        return ImageLoaders.executeBlocking(loader, b.build());
    }
    static coil3.size.Size sz(int w, int h) { return SizeKt.Size(w, h); }
    static Bitmap bmp(ImageResult r) { return ((BitmapImage) r.getImage()).getBitmap(); }
    static String desc(ImageResult r) {
        if (r instanceof SuccessResult s) {
            Bitmap b = ((BitmapImage) s.getImage()).getBitmap();
            return "SUCCESS " + b.getWidth() + "x" + b.getHeight() + " " + b.getColorType() + " " + b.getAlphaType()
                + " colorSpace=" + (b.getColorSpace() == null ? "null" : "set") + " isSampled=" + s.isSampled()
                + " source=" + s.getDataSource();
        }
        return "ERROR " + ((ErrorResult) r).getThrowable();
    }
    static String empty(Bitmap b) {
        int zero = 0; int n = b.getWidth() * b.getHeight(); int firstEmptyRow = -1;
        for (int y = 0; y < b.getHeight(); y++) { int rowZero = 0;
            for (int x = 0; x < b.getWidth(); x++) if (b.getColor(x, y) == 0) { zero++; rowZero++; }
            if (rowZero == b.getWidth() && firstEmptyRow < 0) firstEmptyRow = y; }
        return String.format("transparent pixels %.1f%%, first fully empty row %d of %d, bottom-left pixel %s", 100.0 * zero / n, firstEmptyRow, b.getHeight(), hex(b.getColor(0, b.getHeight() - 1)));
    }
    static long status(String key) throws Exception {
        for (String l : Files.readAllLines(Path.of("/proc/self/status"))) if (l.startsWith(key)) return Long.parseLong(l.replaceAll("[^0-9]", ""));
        return -1;
    }
    static void resetPeak() throws Exception { Files.writeString(Path.of("/proc/self/clear_refs"), "5"); }

    public static void main(String[] a) throws Exception {
        IMG = a[0]; ASSETS = a[1]; OUT = a[2]; String JXL = a[3];
        Files.createDirectories(Path.of(OUT));
        loader = new ImageLoader.Builder(CTX).build();
        Graphics.Companion g = Graphics.Companion;

        System.out.println("== 1 nearest neighbour: 256x256, 1 px black/white columns -> 64x64");
        Bitmap st = bmp(load(read(IMG + "/stripes.png"), sz(64, 64)));
        TreeMap<String, Integer> hist = new TreeMap<>();
        for (int y = 0; y < st.getHeight(); y++) for (int x = 0; x < st.getWidth(); x++) hist.merge(hex(st.getColor(x, y)), 1, Integer::sum);
        System.out.println("   output " + st.getWidth() + "x" + st.getHeight() + " histogram " + hist);

        System.out.println("== 2 photo at 1/4 (written for comparison)");
        byte[] photo = read(ASSETS + "/normal.jpg");
        Bitmap q = bmp(load(photo, sz(270, 338)));
        Files.write(Path.of(OUT, "coil.png"), org.jetbrains.skia.Image.Companion.makeFromBitmap(q).encodeToData(EncodedImageFormat.PNG, 100, 0).getBytes());
        org.jetbrains.skia.Image full = org.jetbrains.skia.Image.Companion.makeFromEncoded(photo);
        Object[][] modes = {{"linear", SamplingMode.Companion.getLINEAR()}, {"mipmap", new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR)}, {"mitchell", SamplingMode.Companion.getMITCHELL()}};
        for (Object[] m : modes) {
            Bitmap o = new Bitmap(); o.allocN32Pixels(q.getWidth(), q.getHeight(), false);
            new org.jetbrains.skia.Canvas(o, new SurfaceProps()).drawImageRect(full, Rect.Companion.makeWH(full.getWidth(), full.getHeight()), Rect.Companion.makeWH(o.getWidth(), o.getHeight()), (SamplingMode) m[1], null, true);
            Files.write(Path.of(OUT, m[0] + ".png"), org.jetbrains.skia.Image.Companion.makeFromBitmap(o).encodeToData(EncodedImageFormat.PNG, 100, 0).getBytes());
        }
        System.out.println("   coil output " + q.getWidth() + "x" + q.getHeight());

        System.out.println("== 3 Display P3 image");
        int[] p3 = {0xFFFF0000, 0xFF00FF00, 0xFFC86432};
        Bitmap src = new Bitmap(); src.allocPixels(new ImageInfo(3, 1, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.Companion.getDisplayP3()));
        byte[] raw = new byte[12]; for (int i = 0; i < 3; i++) { raw[4*i] = (byte)(p3[i] >> 16); raw[4*i+1] = (byte)(p3[i] >> 8); raw[4*i+2] = (byte) p3[i]; raw[4*i+3] = (byte) 255; }
        src.installPixels(new ImageInfo(3, 1, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.Companion.getDisplayP3()), raw, 12);
        byte[] p3png = org.jetbrains.skia.Image.Companion.makeFromBitmap(src).encodeToData(EncodedImageFormat.PNG, 100, 0).getBytes();
        System.out.println("   png has iCCP chunk: " + new String(p3png, "ISO-8859-1").contains("iCCP"));
        ImageResult pr = load(p3png, coil3.size.Size.ORIGINAL);
        Bitmap pb = bmp(pr);
        Bitmap right = new Bitmap(); right.allocPixels(new ImageInfo(3, 1, ColorType.BGRA_8888, ColorAlphaType.PREMUL, ColorSpace.Companion.getSRGB()));
        new org.jetbrains.skia.Canvas(right, new SurfaceProps()).drawImage(org.jetbrains.skia.Image.Companion.makeFromEncoded(p3png), 0f, 0f);
        System.out.println("   " + desc(pr));
        for (int i = 0; i < 3; i++) System.out.println("   stored P3 value " + hex(p3[i]) + "  Coil " + hex(pb.getColor(i, 0)) + "  converted to sRGB " + hex(right.getColor(i, 0)));

        System.out.println("== 4 damaged files");
        for (String f : new String[]{"half.jpg", "half.png", "half.webp", "flipped.png"}) {
            String path = "file://" + IMG + "/" + f;
            ImageResult r1 = load(path, coil3.size.Size.ORIGINAL);
            System.out.println("   " + f + ": " + desc(r1) + (r1 instanceof SuccessResult ? "; " + empty(bmp(r1)) : ""));
            if (r1 instanceof SuccessResult) System.out.println("      second request: " + desc(load(path, coil3.size.Size.ORIGINAL)));
        }
        System.out.println("   malformed.jpg: " + desc(load(read(ASSETS + "/malformed.jpg"), coil3.size.Size.ORIGINAL)));

        System.out.println("== 5 formats");
        String[] fs = {ASSETS + "/animated.gif", ASSETS + "/animated.webp", IMG + "/anim.png", ASSETS + "/16_bit.png", ASSETS + "/kimono.avif", IMG + "/anim.avif", ASSETS + "/exif/basic.heic", ASSETS + "/static.heif", JXL,
            IMG + "/fmt.bmp", IMG + "/fmt.ico", IMG + "/fmt.tiff", IMG + "/fmt.jp2", IMG + "/fmt.ppm", IMG + "/thin.png"};
        for (String f : fs) System.out.println("   " + Path.of(f).getFileName() + ": " + desc(load(read(f), coil3.size.Size.ORIGINAL)));
        System.out.println("   thin.png (2000x1) fitted into 100x100: " + desc(load(read(IMG + "/thin.png"), sz(100, 100))));
        for (String e : new String[]{"jpg", "png"}) { StringBuilder sb = new StringBuilder("   exif 1-8 ." + e + ":");
            for (int i = 1; i <= 8; i++) { Bitmap b = bmp(load(read(ASSETS + "/exif/" + i + "." + e), sz(108, 135))); sb.append(" ").append(b.getWidth()).append("x").append(b.getHeight()).append("/").append(hex(b.getColor(5, 5))); }
            System.out.println(sb); }

        System.out.println("== 6 SVG");
        String px = Base64.getEncoder().encodeToString(read(IMG + "/thin.png"));
        String H = "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" viewBox=\"0 0 100 100\">";
        LinkedHashMap<String, String> svgs = new LinkedHashMap<>();
        svgs.put("plain rect", H + "<rect width=\"100\" height=\"100\" fill=\"#ff0000\"/></svg>");
        svgs.put("inline style", H + "<rect width=\"100\" height=\"100\" style=\"fill:#ff0000\"/></svg>");
        svgs.put("<style> class", H + "<style>.a{fill:#ff0000}</style><rect class=\"a\" width=\"100\" height=\"100\"/></svg>");
        svgs.put("<text>", H + "<text x=\"5\" y=\"70\" font-size=\"60\" fill=\"#ff0000\">Hi</text></svg>");
        svgs.put("<image> data URI", H + "<image x=\"0\" y=\"0\" width=\"100\" height=\"100\" preserveAspectRatio=\"none\" xlink:href=\"data:image/png;base64," + px + "\"/></svg>");
        svgs.put("<symbol>+<use>", H + "<symbol id=\"s\" viewBox=\"0 0 10 10\"><rect width=\"10\" height=\"10\" fill=\"#ff0000\"/></symbol><use xlink:href=\"#s\" width=\"100\" height=\"100\"/></svg>");
        svgs.put("<defs>+<use>", H + "<defs><rect id=\"s\" width=\"100\" height=\"100\" fill=\"#ff0000\"/></defs><use xlink:href=\"#s\"/></svg>");
        svgs.put("gradient", H + "<defs><linearGradient id=\"g\"><stop offset=\"0\" stop-color=\"#ff0000\"/><stop offset=\"1\" stop-color=\"#ff0000\"/></linearGradient></defs><rect width=\"100\" height=\"100\" fill=\"url(#g)\"/></svg>");
        for (Map.Entry<String, String> e : svgs.entrySet()) {
            ImageResult r = load(e.getValue().getBytes("UTF-8"), sz(100, 100));
            if (r instanceof SuccessResult) { Bitmap b = bmp(r); int n = 0; for (int y = 0; y < 100; y++) for (int x = 0; x < 100; x++) if (b.getColor(x, y) != 0) n++;
                System.out.println("   " + e.getKey() + ": painted " + n + " of 10000 pixels, centre " + hex(b.getColor(50, 50))); }
            else System.out.println("   " + e.getKey() + ": " + desc(r));
        }

        System.out.println("== 7 Image.draw and toBitmap");
        Bitmap red = new Bitmap(); red.allocN32Pixels(10, 10, false); red.erase(0xFFFF0000);
        BitmapImage ri = Image_nonAndroidKt.asImage(red);
        Bitmap cv = new Bitmap(); cv.allocN32Pixels(40, 40, false); cv.erase(0);
        org.jetbrains.skia.Canvas c = new org.jetbrains.skia.Canvas(cv, new SurfaceProps()); c.translate(10f, 10f); c.scale(2f, 2f); ri.draw(c);
        int minX = 99, minY = 99, maxX = -1, maxY = -1; for (int y = 0; y < 40; y++) for (int x = 0; x < 40; x++) if (cv.getColor(x, y) != 0) { minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); }
        System.out.println("   10x10 image drawn after translate(10,10) scale(2): painted x " + minX + ".." + maxX + ", y " + minY + ".." + maxY + " (expected 10..29)");
        Bitmap t = Image_nonAndroidKt.toBitmap(ri, 20, 20); int n = 0; for (int y = 0; y < 20; y++) for (int x = 0; x < 20; x++) if (t.getColor(x, y) != 0) n++;
        System.out.println("   toBitmap(20, 20) of a 10x10 image: " + n + " of 400 pixels painted");

        System.out.println("== 8 decodes in flight (each decoder sleeps 150 ms, 200 requests)");
        AtomicInteger active = new AtomicInteger(), max = new AtomicInteger();
        Decoder.Factory slow = (res, opt, il) -> new Decoder() {
            public Object decode(Continuation<? super DecodeResult> k) {
                int now = active.incrementAndGet(); max.accumulateAndGet(now, Math::max);
                try { Thread.sleep(150); } catch (InterruptedException e) { throw new RuntimeException(e); }
                active.decrementAndGet(); return new DecodeResult(ri, false);
            } };
        ImageLoader many = new ImageLoader.Builder(CTX).mainCoroutineContext(kotlinx.coroutines.Dispatchers.getDefault()).components(new ComponentRegistry.Builder().add(slow).build()).build();
        List<Disposable> ds = new ArrayList<>();
        for (int i = 0; i < 200; i++) ds.add(many.enqueue(new ImageRequest.Builder(CTX).data(new byte[]{1, 2, 3, (byte) i}).build()));
        for (Disposable d : ds) while (!d.getJob().isCompleted()) Thread.sleep(5);
        System.out.println("   highest number at once: " + max.get());

        System.out.println("== 9 native memory: 12 MP JPEG to 200x200");
        for (String f : new String[]{"rot1.jpg", "rot6.jpg"}) {
            g.purgeAllCaches(); System.gc(); Thread.sleep(200);
            byte[] d = read(IMG + "/" + f); long cache0 = g.getResourceCacheTotalUsed(); resetPeak(); long rss0 = status("VmRSS");
            ImageResult r = load(d, sz(200, 200)); long peak = status("VmHWM"); long cache1 = g.getResourceCacheTotalUsed();
            System.out.printf("   %s: %s%n      peak above the start %.1f MB; Skia raster cache %.1f MB before, %.1f MB after the result was returned%n", f, desc(r), (peak - rss0) / 1024.0, cache0 / 1048576.0, cache1 / 1048576.0);
            load(read(IMG + "/stripes.png"), sz(64, 64));
            System.out.printf("      raster cache after one more small request %.1f MB (limit %.1f MB)%n", g.getResourceCacheTotalUsed() / 1048576.0, g.getResourceCacheTotalLimit() / 1048576.0);
        }
        System.exit(0);
    }
}
