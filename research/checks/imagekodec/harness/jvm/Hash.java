import io.github.yuroyami.imagekodec.*;
import io.github.yuroyami.imagekodec.heic.ImageKodecHeic;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;

/** One line per file with a checksum of its pixels: run it with two builds and compare. Hash <dir> [regex]; Hash prefix <file> <percent> <out.png> */
public final class Hash {
    static String crc(KiteBitmap b) {
        ByteBuffer x = ByteBuffer.allocate(b.getArgb().length * 4); x.asIntBuffer().put(b.getArgb());
        CRC32 c = new CRC32(); c.update(x); return b.getWidth() + "x" + b.getHeight() + " " + Long.toHexString(c.getValue());
    }
    public static void main(String[] a) throws Exception {
        ImageKodecHeic.INSTANCE.install();
        ImageKodec k = ImageKodec.INSTANCE; ColorTarget src = ColorTarget.Source.INSTANCE;
        if (a[0].equals("prefix")) {
            byte[] d = Files.readAllBytes(Path.of(a[1])); d = Arrays.copyOf(d, d.length * Integer.parseInt(a[2]) / 100);
            KiteBitmap b = k.decode(d, false, src, null);
            BufferedImage i = new BufferedImage(b.getWidth(), b.getHeight(), BufferedImage.TYPE_INT_ARGB);
            i.setRGB(0, 0, b.getWidth(), b.getHeight(), b.getArgb(), 0, b.getWidth());
            javax.imageio.ImageIO.write(i, "png", new java.io.File(a[3])); return;
        }
        List<Path> files = new ArrayList<>(); try (var s = Files.walk(Path.of(a[0]))) { s.filter(Files::isRegularFile).forEach(files::add); } Collections.sort(files);
        for (Path f : files) {
            if (a.length > 1 && !f.getFileName().toString().matches(a[1])) continue;
            byte[] d = Files.readAllBytes(f); String full, small;
            try { full = crc(k.decode(d, false, src, null)); } catch (Throwable e) { full = e.getClass().getSimpleName() + ": " + e.getMessage(); }
            try { ImageInfo i = k.probe(d); small = crc(k.decodeDownscaledTo(d, Math.max(1, i.getWidth() / 3), Math.max(1, i.getHeight() / 3), false, src, null)); } catch (Throwable e) { small = e.getClass().getSimpleName(); }
            System.out.println(Path.of(a[0]).relativize(f) + "\t" + full + "\t" + small);
        }
    }
}
