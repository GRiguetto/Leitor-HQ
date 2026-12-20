package hq.desktop;

import hq.core.Comic;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;

/** Miniaturas das capas (240 px de largura) salvas em ~/.leitor-hq/covers. */
final class Covers {
    static File file(String id) { return new File(Dirs.COVERS, id + ".jpg"); }

    static boolean save(Comic c, byte[] data) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(data));
            if (img == null) return false;
            int w = 240;
            int h = Math.max(1, img.getHeight() * w / img.getWidth());
            Image scaled = img.getScaledInstance(w, h, Image.SCALE_SMOOTH);
            BufferedImage rgb = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = rgb.createGraphics();
            g.drawImage(scaled, 0, 0, java.awt.Color.WHITE, null);
            g.dispose();
            return ImageIO.write(rgb, "jpg", file(c.id));
        } catch (Exception | OutOfMemoryError e) {
            return false;
        }
    }

    private Covers() {}
}
