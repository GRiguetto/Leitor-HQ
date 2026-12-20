package hq.core;

import java.util.ArrayList;
import java.util.List;

/** Monta as "telas" de leitura: uma página, ou duas lado a lado no modo duas páginas. */
public final class Spreads {
    private Spreads() {}

    /**
     * @param wide  wide[i] = página i é mais larga que alta (página dupla) e fica sozinha
     * @param coverAlone a capa (página 1) fica sozinha, como numa revista impressa
     */
    public static List<int[]> build(int pageCount, boolean[] wide, boolean twoPage, boolean coverAlone) {
        List<int[]> out = new ArrayList<>();
        if (!twoPage) {
            for (int i = 0; i < pageCount; i++) out.add(new int[]{i});
            return out;
        }
        int i = 0;
        if (coverAlone && pageCount > 0) { out.add(new int[]{0}); i = 1; }
        while (i < pageCount) {
            boolean w = wide != null && i < wide.length && wide[i];
            boolean nextWide = wide != null && i + 1 < wide.length && wide[i + 1];
            if (!w && i + 1 < pageCount && !nextWide) {
                out.add(new int[]{i, i + 1});
                i += 2;
            } else {
                out.add(new int[]{i});
                i++;
            }
        }
        return out;
    }

    /** Índice da tela que contém a página. */
    public static int indexOfPage(List<int[]> spreads, int page) {
        for (int s = 0; s < spreads.size(); s++)
            for (int p : spreads.get(s)) if (p == page) return s;
        return Math.max(0, Math.min(page, spreads.size() - 1));
    }
}
