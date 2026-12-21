package hq.android;

import android.content.Context;
import android.content.SharedPreferences;

/** Configurações do leitor, guardadas em SharedPreferences. */
final class Settings {
    private static final String FILE = "reader";

    static final String[] EFFECTS = {"Deslizar", "Desvanecer", "Profundidade", "Cubo 3D", "Nenhum"};
    static final String[] ZONES = {"Estreita (25%)", "Média (33%)", "Larga (45%)"};
    static final float[] ZONE_FRACTION = {0.25f, 0.33f, 0.45f};
    static final String[] MAX_ZOOMS = {"3x", "4x", "6x", "8x"};
    static final float[] MAX_ZOOM_VALUE = {3f, 4f, 6f, 8f};
    static final String[] ORIENTATIONS = {"Automática", "Sempre em pé", "Sempre deitado"};
    static final String[] QUALITIES = {"Economia (menos memória)", "Normal", "Alta (mais nítida)"};
    static final int[] QUALITY_SIDE = {2000, 3000, 4096};
    static final int[] QUALITY_SPREAD_H = {1600, 2200, 3000};

    final SharedPreferences p;

    Settings(Context c) {
        p = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    private int idx(String key, int def, int size) {
        int v = p.getInt(key, def);
        return v < 0 || v >= size ? def : v;
    }

    // --- controlados também dentro do leitor
    boolean twoPage() { return p.getBoolean("two", false); }
    boolean rtl() { return p.getBoolean("rtl", false); }
    int effect() { return idx("fx", 0, EFFECTS.length); }

    // --- virar página
    /** Permitir virar deslizando o dedo (desligado por padrão: só toque nas laterais). */
    boolean swipe() { return p.getBoolean("swipe", false); }
    boolean invertTap() { return p.getBoolean("invertTap", false); }
    int zone() { return idx("zone", 1, ZONES.length); }
    float zoneFraction() { return ZONE_FRACTION[zone()]; }
    boolean tapWhenZoomed() { return p.getBoolean("tapZoomed", true); }
    boolean volumeKeys() { return p.getBoolean("volume", true); }

    // --- zoom
    boolean doubleTapZoom() { return p.getBoolean("dbltap", false); }
    int maxZoomIndex() { return idx("maxzoom", 2, MAX_ZOOMS.length); }
    float maxZoom() { return MAX_ZOOM_VALUE[maxZoomIndex()]; }

    // --- leitura
    boolean coverAlone() { return p.getBoolean("coverAlone", true); }

    // --- tela
    boolean keepOn() { return p.getBoolean("keepOn", true); }
    boolean immersive() { return p.getBoolean("immersive", true); }
    int orientation() { return idx("orient", 0, ORIENTATIONS.length); }

    // --- memória
    int quality() { return idx("quality", 1, QUALITIES.length); }
    int maxSide() { return QUALITY_SIDE[quality()]; }
    int spreadHeight() { return QUALITY_SPREAD_H[quality()]; }

    /** Muda quando alguma configuração que exige recriar a tela do leitor muda. */
    String signature() {
        return swipe() + "|" + invertTap() + "|" + zone() + "|" + tapWhenZoomed() + "|" + volumeKeys()
                + "|" + doubleTapZoom() + "|" + maxZoomIndex() + "|" + coverAlone() + "|" + keepOn()
                + "|" + immersive() + "|" + orientation() + "|" + quality();
    }

    void resetAll() { p.edit().clear().apply(); }
}
