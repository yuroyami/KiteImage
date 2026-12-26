import coil3.*; import coil3.request.*; import coil3.size.*;
import java.nio.file.Files; import org.jetbrains.skia.*;
public class Probe5 {
    static long status(String key) throws Exception { for (String l : Files.readAllLines(java.nio.file.Path.of("/proc/self/status"))) if (l.startsWith(key)) return Long.parseLong(l.replaceAll("[^0-9]", "")); return -1; }
    interface Work { String run() throws Exception; }
    static void go(String name, Work w) throws Exception {
        double best = 1e9, peak = 0; String res = ""; w.run();
        for (int i = 0; i < 3; i++) { Graphics.Companion.purgeAllCaches(); System.gc(); Thread.sleep(150);
            Files.writeString(java.nio.file.Path.of("/proc/self/clear_refs"), "5"); long r0 = status("VmRSS"), t = System.nanoTime(); res = w.run();
            best = Math.min(best, (System.nanoTime() - t) / 1e6); peak = Math.max(peak, (status("VmHWM") - r0) / 1024.0); }
        System.out.printf("   %-34s %-22s peak above the start %.1f MB, best of 3 about %.0f ms%n", name, res, peak, best);
    }
    public static void main(String[] a) throws Exception {
        ImageLoader l = new ImageLoader.Builder(PlatformContext.INSTANCE).build();
        for (String f : new String[]{"exif/large_metadata.jpg", "exif/large_metadata_normalized.jpg"}) {
            byte[] d = Files.readAllBytes(java.nio.file.Path.of(a[0], f));
            Codec probe = Codec.Companion.makeFromData(Data.Companion.makeFromBytes(d, 0, d.length)); int W = probe.getWidth(), H = probe.getHeight();
            System.out.println(f + " stored " + W + "x" + H + " orientation " + probe.getEncodedOrigin() + " " + d.length + " bytes");
            go("Coil 3.7.0 to 378x504", () -> { ImageResult r = ImageLoaders.executeBlocking(l, new ImageRequest.Builder(PlatformContext.INSTANCE).data(d).size(378, 504).precision(Precision.INEXACT).build()); Bitmap b = ((BitmapImage) r.getImage()).getBitmap(); return b.getWidth() + "x" + b.getHeight(); });
            go("Skiko Codec at 1/8 (not rotated)", () -> { Data data = Data.Companion.makeFromBytes(d, 0, d.length); Codec c = Codec.Companion.makeFromData(data); Bitmap b = new Bitmap(); b.allocPixels(new ImageInfo(W / 8, H / 8, ColorType.Companion.getN32(), ColorAlphaType.PREMUL, ColorSpace.Companion.getSRGB())); c.readPixels(b); String s = b.getWidth() + "x" + b.getHeight(); c.close(); data.close(); b.close(); return s; });
        }
        System.exit(0);
    }
}
