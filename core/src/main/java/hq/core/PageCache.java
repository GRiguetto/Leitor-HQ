package hq.core;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Descompacta o quadrinho para uma pasta de cache (uma vez) e devolve as páginas como arquivos.
 * Assim abrir de novo é instantâneo e a memória fica livre: só a página na tela vira imagem.
 */
public final class PageCache {
    private static final int KEEP_OTHERS = 2;

    private PageCache() {}

    public static List<File> prepare(File archive, String id, File cacheRoot, ComicArchive.Progress progress)
            throws IOException {
        File dir = new File(cacheRoot, id);
        File ok = new File(dir, ".ok");
        if (ok.isFile()) {
            List<File> pages = listPages(dir);
            if (!pages.isEmpty()) {
                dir.setLastModified(System.currentTimeMillis());
                return pages;
            }
        }
        prune(cacheRoot, id);
        deleteRecursive(dir);
        dir.mkdirs();
        List<File> pages = ComicArchive.extractAll(archive, dir, progress);
        ok.createNewFile();
        return pages;
    }

    public static List<File> listPages(File dir) {
        File[] files = dir.listFiles((d, name) -> !name.startsWith("."));
        if (files == null) return new ArrayList<>();
        Arrays.sort(files, Comparator.comparing(File::getName));
        return new ArrayList<>(Arrays.asList(files));
    }

    /** Mantém no cache só os últimos quadrinhos lidos. */
    private static void prune(File cacheRoot, String keepId) {
        File[] dirs = cacheRoot.listFiles(File::isDirectory);
        if (dirs == null) return;
        Arrays.sort(dirs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        int kept = 0;
        for (File d : dirs) {
            if (d.getName().equals(keepId)) continue;
            if (kept < KEEP_OTHERS) { kept++; continue; }
            deleteRecursive(d);
        }
    }

    public static void deleteRecursive(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        f.delete();
    }
}
