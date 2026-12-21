package hq.core;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Descompacta o quadrinho para uma pasta de cache (uma vez) e devolve as páginas como arquivos.
 * Assim abrir de novo é instantâneo e a memória fica livre: só a página na tela vira imagem.
 */
public final class PageCache {
    /** Limite padrão do cache: 1 GB. */
    public static final long DEFAULT_MAX_BYTES = 1L << 30;

    private PageCache() {}

    public static List<File> prepare(File archive, String id, File cacheRoot, ComicArchive.Progress progress)
            throws IOException {
        return prepare(archive, id, cacheRoot, DEFAULT_MAX_BYTES, progress);
    }

    /**
     * @param maxBytes tamanho máximo do cache; os quadrinhos abertos há mais tempo saem primeiro.
     *                 Zero ou negativo = sem limite.
     */
    public static List<File> prepare(File archive, String id, File cacheRoot, long maxBytes,
                                     ComicArchive.Progress progress) throws IOException {
        File dir = new File(cacheRoot, id);
        File ok = new File(dir, ".ok");
        if (ok.isFile()) {
            List<File> pages = listPages(dir);
            if (!pages.isEmpty()) {
                dir.setLastModified(System.currentTimeMillis());
                return pages;
            }
        }
        deleteRecursive(dir);
        dir.mkdirs();
        List<File> pages = ComicArchive.extractAll(archive, dir, progress);
        ok.createNewFile();
        prune(cacheRoot, id, maxBytes);
        return pages;
    }

    public static List<File> listPages(File dir) {
        File[] files = dir.listFiles((d, name) -> !name.startsWith("."));
        if (files == null) return new ArrayList<>();
        Arrays.sort(files, Comparator.comparing(File::getName));
        return new ArrayList<>(Arrays.asList(files));
    }

    /** Tamanho total de uma pasta, em bytes. */
    public static long sizeOf(File f) {
        if (f == null) return 0;
        File[] kids = f.listFiles();
        if (kids == null) return f.length();
        long total = 0;
        for (File k : kids) total += sizeOf(k);
        return total;
    }

    /** Apaga os quadrinhos mais antigos do cache até caber no limite. O quadrinho atual nunca é apagado. */
    public static void prune(File cacheRoot, String keepId, long maxBytes) {
        File[] dirs = cacheRoot.listFiles(File::isDirectory);
        if (dirs == null) return;
        Arrays.sort(dirs, (a, b) -> Long.compare(b.lastModified(), a.lastModified())); // mais recente primeiro
        long total = 0;
        long[] sizes = new long[dirs.length];
        for (int i = 0; i < dirs.length; i++) {
            if (!new File(dirs[i], ".ok").isFile() && !dirs[i].getName().equals(keepId)) {
                deleteRecursive(dirs[i]); // sobra de extração interrompida
                dirs[i] = null;
                continue;
            }
            sizes[i] = sizeOf(dirs[i]);
            total += sizes[i];
        }
        if (maxBytes <= 0) return;
        for (int i = dirs.length - 1; i >= 0 && total > maxBytes; i--) { // do mais antigo para o mais novo
            if (dirs[i] == null || dirs[i].getName().equals(keepId)) continue;
            deleteRecursive(dirs[i]);
            total -= sizes[i];
        }
    }

    public static void deleteRecursive(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        f.delete();
    }
}
