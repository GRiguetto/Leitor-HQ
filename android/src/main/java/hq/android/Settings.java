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

    static final String[] COLUMNS = {"Automático", "2", "3", "4", "5"};
    static final int[] COLUMN_VALUE = {0, 2, 3, 4, 5};
    static final String[] CACHE_LIMITS = {"256 MB", "512 MB", "1 GB", "2 GB", "Sem limite"};
    static final long[] CACHE_BYTES = {256L << 20, 512L << 20, 1L << 30, 2L << 30, 0L};
    static final String[] BRIGHTNESS = {"Do sistema", "10%", "25%", "50%", "75%", "100%"};
    static final float[] BRIGHTNESS_VALUE = {-1f, 0.1f, 0.25f, 0.5f, 0.75f, 1f};
    static final String[] TONES = {"Normal", "Sépia", "Cinza", "Luz amarelada (menos azul)"};
    static final String[] LONG_PRESS = {"Nada", "Salvar a página", "Abrir/fechar o menu"};

    static final String[] NEXT_EDITION = {"Abrir automaticamente", "Perguntar antes", "Não abrir"};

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

    /** 0 = nada, 1 = salvar página, 2 = abrir/fechar o menu. */
    int longPress() { return idx("longpress", 0, LONG_PRESS.length); }
    boolean haptic() { return p.getBoolean("haptic", false); }

    /** Ao tentar avançar na última página: 0 = abrir a próxima edição, 1 = perguntar, 2 = nada. */
    int nextEdition() { return idx("nextEd", 0, NEXT_EDITION.length); }
    boolean nextSkipRead() { return p.getBoolean("nextSkip", false); }

    // --- zoom
    boolean doubleTapZoom() { return p.getBoolean("dbltap", false); }
    int maxZoomIndex() { return idx("maxzoom", 2, MAX_ZOOMS.length); }
    float maxZoom() { return MAX_ZOOM_VALUE[maxZoomIndex()]; }

    // --- leitura
    boolean coverAlone() { return p.getBoolean("coverAlone", true); }
    /** Liga o modo duas páginas ao deitar o celular e desliga em pé. */
    boolean autoTwo() { return p.getBoolean("autoTwo", false); }

    // --- tela
    boolean keepOn() { return p.getBoolean("keepOn", true); }
    boolean immersive() { return p.getBoolean("immersive", true); }
    int orientation() { return idx("orient", 0, ORIENTATIONS.length); }

    float brightness() { return BRIGHTNESS_VALUE[idx("bright", 0, BRIGHTNESS.length)]; }
    int tone() { return idx("tone", 0, TONES.length); }

    // --- biblioteca
    /** Usar série e número do ComicInfo.xml como título e coleção (só do que o usuário não mudou). */
    boolean comicInfo() { return p.getBoolean("comicInfo", true); }
    /** Pasta compartilhada para sincronizar o progresso com outros aparelhos ("" = desligado). */
    String syncDir() { return p.getString("syncDir", ""); }
    /** Identifica este aparelho nos arquivos de sincronização. Fica igual mesmo ao restaurar os padrões. */
    String deviceId() {
        String id = p.getString("deviceId", "");
        if (id.isEmpty()) {
            id = "celular-" + java.util.UUID.randomUUID().toString().substring(0, 8);
            p.edit().putString("deviceId", id).apply();
        }
        return id;
    }
    /** 0 = automático (pela largura da tela). */
    int columns() { return COLUMN_VALUE[idx("cols", 0, COLUMNS.length)]; }

    // --- memória
    long cacheBytes() { return CACHE_BYTES[idx("cacheMb", 2, CACHE_LIMITS.length)]; }
    int quality() { return idx("quality", 1, QUALITIES.length); }
    int maxSide() { return QUALITY_SIDE[quality()]; }
    int spreadHeight() { return QUALITY_SPREAD_H[quality()]; }

    /** Muda quando alguma configuração que exige recriar a tela do leitor muda. */
    String signature() {
        return swipe() + "|" + invertTap() + "|" + zone() + "|" + tapWhenZoomed() + "|" + volumeKeys()
                + "|" + doubleTapZoom() + "|" + maxZoomIndex() + "|" + coverAlone() + "|" + autoTwo() + "|" + keepOn()
                + "|" + immersive() + "|" + orientation() + "|" + quality()
                + "|" + longPress() + "|" + haptic() + "|" + tone() + "|" + brightness();
    }

    void resetAll() {
        String id = deviceId();
        p.edit().clear().putString("deviceId", id).apply();
    }
}
