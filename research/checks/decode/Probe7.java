import java.nio.file.*; import org.jetbrains.skia.*;
/** What Skiko's Codec reports for cut files, and whether it converts colour, without any Coil code. */
public class Probe7 {
    public static void main(String[] a) throws Exception {
        Bitmap src = new Bitmap(); src.allocPixels(new ImageInfo(8, 8, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.Companion.getDisplayP3()));
        byte[] raw = new byte[256]; for (int i = 0; i < 64; i++) { raw[4*i] = (byte) 0xC8; raw[4*i+1] = 0x64; raw[4*i+2] = 0x32; raw[4*i+3] = (byte) 255; }
        src.installPixels(new ImageInfo(8, 8, ColorType.RGBA_8888, ColorAlphaType.PREMUL, ColorSpace.Companion.getDisplayP3()), raw, 32);
        Files.write(java.nio.file.Path.of("img/p3.png"), org.jetbrains.skia.Image.Companion.makeFromBitmap(src).encodeToData(EncodedImageFormat.PNG, 100, 0).getBytes());
        for (String f : a) {
            byte[] d = Files.readAllBytes(java.nio.file.Path.of(f)); String r;
            Codec c = Codec.Companion.makeFromData(Data.Companion.makeFromBytes(d, 0, d.length)); Bitmap b = new Bitmap();
            int k = f.endsWith(".jpg") ? 8 : 1;
            b.allocPixels(new ImageInfo((c.getWidth() + k - 1) / k, (c.getHeight() + k - 1) / k, ColorType.Companion.getN32(), ColorAlphaType.PREMUL, ColorSpace.Companion.getSRGB()));
            try { c.readPixels(b); r = "ok"; } catch (Throwable t) { r = t.getClass().getSimpleName() + ": " + t.getMessage(); }
            System.out.printf("%-24s %dx%d -> %dx%d  %s; pixel (2,2) %08X, last row alpha %02X%n", java.nio.file.Path.of(f).getFileName(), c.getWidth(), c.getHeight(), b.getWidth(), b.getHeight(), r, b.getColor(2, 2), b.getColor(2, b.getHeight() - 1) >>> 24);
        }
        System.exit(0);
    }
}
