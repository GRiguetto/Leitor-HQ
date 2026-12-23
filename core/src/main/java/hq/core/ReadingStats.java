package hq.core;

import java.util.*;

/** Números da biblioteca e da leitura, para a janela de estatísticas. */
public final class ReadingStats {
    public int total, read, reading, unread, favorites, readLater, unreadable;
    public long pagesRead, totalPages, seconds;
    /** Coleção → quantos quadrinhos lidos. */
    public final Map<String, Integer> readByCollection = new LinkedHashMap<>();

    public static ReadingStats of(Collection<Comic> all) {
        ReadingStats s = new ReadingStats();
        Map<String, Integer> counts = new HashMap<>();
        for (Comic c : all) {
            if (c.pageCount < 0) { s.unreadable++; continue; }
            s.total++;
            switch (c.status()) {
                case READ: s.read++; break;
                case READING: s.reading++; break;
                default: s.unread++;
            }
            if (c.favorite) s.favorites++;
            if (c.readLater) s.readLater++;
            s.totalPages += Math.max(0, c.pageCount);
            if (c.status() == Comic.Status.READ) s.pagesRead += Math.max(0, c.pageCount);
            else if (c.status() == Comic.Status.READING) s.pagesRead += c.lastPage + 1;
            s.seconds += c.readSeconds;
            if (c.status() == Comic.Status.READ && c.collection != null) counts.merge(c.collection, 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> b.getValue() != a.getValue().intValue()
                ? b.getValue() - a.getValue() : NaturalOrder.INSTANCE.compare(a.getKey(), b.getKey()));
        for (Map.Entry<String, Integer> e : entries) s.readByCollection.put(e.getKey(), e.getValue());
        return s;
    }

    private static String num(long n) { return String.format(Locale.forLanguageTag("pt-BR"), "%,d", n); }

    /** "2 h 35 min", "12 min" ou "menos de 1 min". */
    public static String duration(long seconds) {
        long min = seconds / 60;
        if (min <= 0) return seconds > 0 ? "menos de 1 min" : "ainda sem registro";
        long h = min / 60;
        return h > 0 ? h + " h " + (min % 60) + " min" : min + " min";
    }

    public String toText() {
        StringBuilder sb = new StringBuilder();
        sb.append("Quadrinhos: ").append(num(total)).append("\n");
        sb.append("  Lidos: ").append(num(read)).append("   Lendo: ").append(num(reading))
                .append("   Não lidos: ").append(num(unread)).append("\n");
        sb.append("Favoritos: ").append(num(favorites)).append("   Ler depois: ").append(num(readLater)).append("\n");
        sb.append("Páginas lidas: ").append(num(pagesRead)).append(" de ").append(num(totalPages)).append("\n");
        sb.append("Tempo de leitura: ").append(duration(seconds)).append("\n");
        if (unreadable > 0) sb.append("Ilegíveis (fora da conta): ").append(num(unreadable)).append("\n");
        if (!readByCollection.isEmpty()) {
            sb.append("\nColeções com mais quadrinhos lidos:\n");
            int i = 0;
            for (Map.Entry<String, Integer> e : readByCollection.entrySet()) {
                if (++i > 5) break;
                sb.append("  ").append(i).append(". ").append(e.getKey()).append(": ").append(e.getValue()).append("\n");
            }
        }
        return sb.toString();
    }
}
