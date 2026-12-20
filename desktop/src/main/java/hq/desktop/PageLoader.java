package hq.desktop;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.image.Image;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;

/** Carrega páginas via ImageIO (aceita JPG, PNG, GIF, BMP e, com os plugins, WebP e JPEG CMYK). */
final class PageLoader {
    private static final int MAX_SIDE = 3000;

    static Image load(File f) throws IOException {
        BufferedImage bi = ImageIO.read(f);
        if (bi == null) throw new IOException("Formato de imagem não suportado: " + f.getName());
        return SwingFXUtils.toFXImage(limit(bi), null);
    }

    private static BufferedImage limit(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        int max = Math.max(w, h);
        if (max <= MAX_SIDE) return src;
        double s = (double) MAX_SIDE / max;
        int nw = Math.max(1, (int) (w * s)), nh = Math.max(1, (int) (h * s));
        BufferedImage out = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, nw, nh, null);
        g.dispose();
        return out;
    }

    /** Lê só o cabeçalho para saber se a página é "larga" (página dupla). */
    static boolean isWide(File f) {
        try (ImageInputStream in = ImageIO.createImageInputStream(f)) {
            if (in == null) return false;
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) return false;
            ImageReader r = it.next();
            try {
                r.setInput(in);
                return r.getWidth(0) > r.getHeight(0);
            } finally {
                r.dispose();
            }
        } catch (Exception e) {
            return false;
        }
    }

    private PageLoader() {}
}
