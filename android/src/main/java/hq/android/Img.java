package hq.android;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Helpers de imagem: decodifica com redução (economiza memória), monta duas páginas e faz miniaturas. */
final class Img {
    private Img() {}

    static int[] bounds(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        return new int[]{o.outWidth, o.outHeight};
    }

    static boolean isWide(File f) {
        int[] b = bounds(f);
        return b[1] > 0 && b[0] > b[1];
    }

    /** Decodifica reduzindo (potência de 2) até o lado maior caber em maxSide. */
    static Bitmap decode(File f, int maxSide) {
        int[] b = bounds(f);
        if (b[0] <= 0 || b[1] <= 0) return null;
        int s = 1;
        while (Math.max(b[0], b[1]) / s > maxSide) s *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = s;
        try {
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError e) {
            o.inSampleSize = s * 2;
            return BitmapFactory.decodeFile(f.getPath(), o);
        }
    }

    /** Junta páginas lado a lado numa imagem só (mesma altura). A ordem da lista é a ordem na tela. */
    static Bitmap spread(List<File> files, int maxH) {
        List<Bitmap> bmps = new ArrayList<>();
        for (File f : files) {
            Bitmap b = decode(f, 3000);
            if (b != null) bmps.add(b);
        }
        if (bmps.isEmpty()) return null;
        int h = 0;
        for (Bitmap b : bmps) h = Math.max(h, b.getHeight());
        h = Math.min(h, maxH);
        int total = 0;
        int[] w = new int[bmps.size()];
        for (int i = 0; i < w.length; i++) {
            Bitmap b = bmps.get(i);
            w[i] = Math.max(1, Math.round(b.getWidth() * (h / (float) b.getHeight())));
            total += w[i];
        }
        Bitmap out = Bitmap.createBitmap(total, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.BLACK);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        int x = 0;
        for (int i = 0; i < w.length; i++) {
            c.drawBitmap(bmps.get(i), null, new Rect(x, 0, x + w[i], h), p);
            x += w[i];
            bmps.get(i).recycle();
        }
        return out;
    }

    /** Miniatura de capa (300 px de largura) salva em JPEG. */
    static boolean saveThumb(byte[] data, File out) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0) return false;
            int s = 1;
            while (o.outWidth / (s * 2) >= 360) s *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = s;
            Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (b == null) return false;
            int w = 300;
            int h = Math.max(1, b.getHeight() * w / b.getWidth());
            Bitmap t = Bitmap.createScaledBitmap(b, w, h, true);
            try (FileOutputStream fo = new FileOutputStream(out)) {
                t.compress(Bitmap.CompressFormat.JPEG, 82, fo);
            }
            if (t != b) t.recycle();
            b.recycle();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }
}
