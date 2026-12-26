import java.nio.file.Files; import java.nio.file.Path; import org.jetbrains.skia.*;
public class Probe4 {
    static long status(String key) throws Exception { for (String l : Files.readAllLines(java.nio.file.Path.of("/proc/self/status"))) if (l.startsWith(key)) return Long.parseLong(l.replaceAll("[^0-9]", "")); return -1; }
    static void go(String name, byte[] d, int w, int h) throws Exception {
        Data data = Data.Companion.makeFromBytes(d, 0, d.length); Codec c = Codec.Companion.makeFromData(data);
        Bitmap b = new Bitmap(); b.allocPixels(new ImageInfo(w, h, ColorType.Companion.getN32(), ColorAlphaType.PREMUL, ColorSpace.Companion.getSRGB()));
        Files.writeString(java.nio.file.Path.of("/proc/self/clear_refs"), "5"); long r0 = status("VmRSS"); String res; long t = System.nanoTime();
        try { c.readPixels(b); res = "OK, centre pixel " + String.format("%08X", b.getColor(w / 2, h / 2)); } catch (Throwable e) { res = "refused: " + e; }
        long ms = (System.nanoTime() - t) / 1000000;
        System.out.printf("   %s %dx%d -> %dx%d: %s; peak above the start %.1f MB (output bitmap %.1f MB), about %d ms%n", name, c.getWidth(), c.getHeight(), w, h, res, (status("VmHWM") - r0) / 1024.0, 4.0 * w * h / 1048576, ms);
        c.close(); b.close(); data.close();
    }
    public static void main(String[] a) throws Exception {
        byte[] j = Files.readAllBytes(java.nio.file.Path.of(a[0], "rot1.jpg")), w = Files.readAllBytes(java.nio.file.Path.of(a[1], "large.webp")), p = Files.readAllBytes(java.nio.file.Path.of(a[1], "large.png")), g = Files.readAllBytes(java.nio.file.Path.of(a[1], "long_frame_delay.gif"));
        go("warm-up jpeg", j, 500, 375); go("jpeg 1/8", j, 500, 375); go("jpeg 3/8", j, 1500, 1125); go("jpeg odd size", j, 501, 376); go("webp", w, 460, 307); go("png", p, 750, 412); go("gif", g, 270, 270);
        System.exit(0);
    }
}
