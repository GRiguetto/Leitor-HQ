package hq.desktop;

import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Configurações do notebook (guardadas nas preferências do usuário). */
final class Cfg {
    static final Preferences P = Preferences.userNodeForPackage(Cfg.class);

    static final String[] ZONES = {"Estreita (25%)", "Média (33%)", "Larga (45%)"};
    static final double[] ZONE_FRACTION = {0.25, 0.33, 0.45};
    static final String[] MAX_ZOOMS = {"3x", "4x", "5x", "8x"};
    static final double[] MAX_ZOOM_VALUE = {3, 4, 5, 8};
    static final String[] QUALITIES = {"Economia (menos memória)", "Normal", "Alta (mais nítida)"};
    static final int[] QUALITY_SIDE = {2000, 3000, 4096};
    static final String[] CACHE_LIMITS = {"256 MB", "512 MB", "1 GB", "2 GB", "Sem limite"};
    static final long[] CACHE_BYTES = {256L << 20, 512L << 20, 1L << 30, 2L << 30, 0L};

    static final String[] NEXT_EDITION = {"Abrir automaticamente", "Perguntar antes", "Não abrir"};

    private Cfg() {}

    static int idx(String key, int def, int size) {
        int v = P.getInt(key, def);
        return v < 0 || v >= size ? def : v;
    }

    static boolean wheelTurns() { return P.getBoolean("wheel", true); }
    static boolean clickTurns() { return P.getBoolean("click", true); }
    static double zoneFraction() { return ZONE_FRACTION[idx("zone", 1, ZONES.length)]; }
    static boolean coverAlone() { return P.getBoolean("coverAlone", true); }
    static boolean fullscreenHidesBars() { return P.getBoolean("fsBars", true); }
    static double maxZoom() { return MAX_ZOOM_VALUE[idx("maxzoom", 2, MAX_ZOOMS.length)]; }
    static int maxSide() { return QUALITY_SIDE[idx("quality", 1, QUALITIES.length)]; }
    static long cacheBytes() { return CACHE_BYTES[idx("cacheMb", 2, CACHE_LIMITS.length)]; }

    /** O que fazer ao tentar avançar na última página: 0 = abrir a próxima edição, 1 = perguntar, 2 = nada. */
    static int nextEdition() { return idx("nextEd", 0, NEXT_EDITION.length); }
    static boolean nextSkipRead() { return P.getBoolean("nextSkip", false); }

    /** Usar série e número do ComicInfo.xml como título e coleção (só do que o usuário não mudou). */
    static boolean useComicInfo() { return P.getBoolean("comicInfo", true); }

    /** Pasta compartilhada para sincronizar o progresso com outros aparelhos ("" = desligado). */
    static String syncDir() { return P.get("syncDir", ""); }

    /** Identifica este aparelho nos arquivos de sincronização. Fica igual mesmo ao restaurar os padrões. */
    static String deviceId() {
        String id = P.get("deviceId", "");
        if (id.isEmpty()) {
            id = "notebook-" + java.util.UUID.randomUUID().toString().substring(0, 8);
            P.put("deviceId", id);
        }
        return id;
    }

    static void resetAll() {
        String id = deviceId();
        try { P.clear(); } catch (BackingStoreException ignored) {}
        P.put("deviceId", id);
    }
}
