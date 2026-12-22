package hq.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;

/** Biblioteca de quadrinhos: lista, progresso, favoritos, coleções. Salva em um JSON. */
public final class Library {
    public enum Filter {
        ALL("Todos"), UNREAD("Não lidos"), READING("Lendo"), READ("Lidos"), FAVORITES("Favoritos"), READ_LATER("Ler depois");
        public final String label;
        Filter(String label) { this.label = label; }
        public boolean accepts(Comic c) {
            switch (this) {
                case UNREAD: return c.status() == Comic.Status.UNREAD;
                case READING: return c.status() == Comic.Status.READING;
                case READ: return c.status() == Comic.Status.READ;
                case FAVORITES: return c.favorite;
                case READ_LATER: return c.readLater;
                default: return true;
            }
        }
        @Override public String toString() { return label; }
    }

    public enum Sort {
        TITLE("Título"), ADDED("Mais recentes"), LAST_OPENED("Última leitura");
        public final String label;
        Sort(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public interface ScanListener { void onFound(int comicsFound, String currentDir); }

    private static final class Data {
        List<String> folders = new ArrayList<>();
        List<Comic> comics = new ArrayList<>();
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final File file;
    private final Map<String, Comic> byId = new LinkedHashMap<>();
    private final List<String> folders = new ArrayList<>();

    public Library(File file) { this.file = file; }

    public static Library load(File file) {
        Library lib = new Library(file);
        if (!file.isFile()) return lib;
        try (Reader r = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            Data d = GSON.fromJson(r, Data.class);
            if (d != null) {
                if (d.comics != null) for (Comic c : d.comics) if (c != null && c.id != null) lib.byId.put(c.id, c);
                if (d.folders != null) lib.folders.addAll(d.folders);
            }
        } catch (Exception e) {
            // JSON corrompido: guarda cópia e começa limpo
            file.renameTo(new File(file.getPath() + ".bak"));
        }
        return lib;
    }

    public synchronized void save() {
        backupIfNeeded();
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                File dir = file.getAbsoluteFile().getParentFile();
                if (dir != null) dir.mkdirs();
                File tmp = new File(file.getPath() + ".tmp");
                Data d = new Data();
                d.folders = new ArrayList<>(folders);
                d.comics = new ArrayList<>(byId.values());
                try (Writer w = new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                    GSON.toJson(d, w);
                }
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException | RuntimeException e) {
                if (attempt == 1) e.printStackTrace();
            }
        }
    }

    public synchronized List<Comic> all() { return new ArrayList<>(byId.values()); }
    public synchronized Comic get(String id) { return byId.get(id); }
    /** Só para testes: coloca um quadrinho na biblioteca sem escanear pasta. */
    synchronized void putForTest(Comic c) { byId.put(c.id, c); }
    public synchronized List<String> folders() { return new ArrayList<>(folders); }
    public synchronized void remove(String id) { byId.remove(id); }

    public synchronized SortedSet<String> collections() {
        SortedSet<String> set = new TreeSet<>(NaturalOrder.INSTANCE);
        for (Comic c : byId.values()) if (c.collection != null && !c.collection.isEmpty()) set.add(c.collection);
        return set;
    }

    // --------------------------------------------------------------- varredura

    public static String idFor(File f) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest(f.getAbsolutePath().getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(f.getAbsolutePath().hashCode());
        }
    }

    private static String prettyTitle(String fileName) {
        int dot = fileName.lastIndexOf('.');
        String t = dot > 0 ? fileName.substring(0, dot) : fileName;
        return t.replace('_', ' ').trim();
    }


    private Comic newComic(File f) {
        Comic c = new Comic();
        c.id = idFor(f);
        c.path = f.getAbsolutePath();
        c.title = prettyTitle(f.getName());
        File parent = f.getAbsoluteFile().getParentFile();
        c.collection = parent != null && parent.getName().length() > 0 ? parent.getName() : "Sem coleção";
        c.addedAt = System.currentTimeMillis();
        c.size = f.length();
        return c;
    }

    /**
     * Coloca um arquivo .cbz/.cbr na biblioteca (usado ao abrir pelo gerenciador de arquivos ou ao arrastar).
     * Se ele já estava na biblioteca, devolve o que já existia, com o progresso.
     * @return o quadrinho, ou null se o arquivo não existe ou não é .cbz/.cbr
     */
    public Comic addFile(File f) {
        if (f == null || !f.isFile() || !ComicArchive.isComicFile(f.getName())) return null;
        Comic c;
        synchronized (this) {
            String id = idFor(f);
            c = byId.get(id);
            if (c == null) {
                c = newComic(f);
                byId.put(id, c);
            }
        }
        save();
        return c;
    }

    /** Procura .cbz/.cbr dentro das pastas. Novos entram na biblioteca; sumidos saem. */
    public int scan(Collection<File> roots, ScanListener listener) {
        final List<File> found = new ArrayList<>();
        final List<File> scanned = new ArrayList<>();
        for (File root : roots) {
            if (root == null || !root.isDirectory()) continue;
            scanned.add(root);
            try {
                Files.walkFileTree(root.toPath(), new SimpleFileVisitor<Path>() {
                    @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                        Path name = dir.getFileName();
                        if (name != null) {
                            String n = name.toString();
                            if (n.startsWith(".") || n.equals("Android") || n.equals("$RECYCLE.BIN")) return FileVisitResult.SKIP_SUBTREE;
                        }
                        return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFile(Path p, BasicFileAttributes a) {
                        Path name = p.getFileName();
                        if (name != null && ComicArchive.isComicFile(name.toString())) {
                            found.add(p.toFile());
                            if (listener != null) {
                                Path parent = p.getParent();
                                listener.onFound(found.size(), parent == null ? "" : parent.toString());
                            }
                        }
                        return FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFileFailed(Path p, IOException e) {
                        return FileVisitResult.CONTINUE; // pasta sem permissão: ignora
                    }
                });
            } catch (IOException ignored) {}
        }

        int added = 0;
        synchronized (this) {
            for (File root : scanned) {
                String p = root.getAbsolutePath();
                if (!folders.contains(p)) folders.add(p);
            }
            Set<String> seen = new HashSet<>();
            for (File f : found) {
                String id = idFor(f);
                seen.add(id);
                if (byId.containsKey(id)) continue;
                Comic c = newComic(f);
                byId.put(id, c);
                added++;
            }
            // remove quem sumiu (só dentro das pastas varridas)
            for (Iterator<Comic> it = byId.values().iterator(); it.hasNext(); ) {
                Comic c = it.next();
                if (seen.contains(c.id) || new File(c.path).exists()) continue;
                for (File root : scanned) {
                    if (c.path.startsWith(root.getAbsolutePath())) { it.remove(); break; }
                }
            }
        }
        save();
        return added;
    }


    // ------------------------------------------------------- backup e troca

    private static final int KEEP_BACKUPS = 7;

    /** Pasta dos backups automáticos (ao lado do library.json). */
    public File backupDir() {
        File dir = file.getAbsoluteFile().getParentFile();
        return new File(dir, "backups");
    }

    /** Uma vez por dia, antes de salvar, guarda uma cópia do arquivo atual. Mantém as 7 mais recentes. */
    private void backupIfNeeded() {
        try {
            if (!file.isFile()) return;
            File dir = backupDir();
            File today = new File(dir, "library-" + java.time.LocalDate.now() + ".json");
            if (today.exists()) return;
            dir.mkdirs();
            Files.copy(file.toPath(), today.toPath(), StandardCopyOption.REPLACE_EXISTING);
            File[] all = dir.listFiles((d, n) -> n.startsWith("library-") && n.endsWith(".json"));
            if (all == null || all.length <= KEEP_BACKUPS) return;
            Arrays.sort(all, Comparator.comparing(File::getName));
            for (int i = 0; i < all.length - KEEP_BACKUPS; i++) all[i].delete();
        } catch (IOException | RuntimeException ignored) {
            // backup é só uma segurança extra: nunca atrapalha o salvamento
        }
    }

    /** Grava uma cópia da biblioteca (progresso, marcadores, favoritos…) no arquivo escolhido. */
    public synchronized void exportTo(File out) throws IOException {
        File dir = out.getAbsoluteFile().getParentFile();
        if (dir != null) dir.mkdirs();
        Data d = new Data();
        d.folders = new ArrayList<>(folders);
        d.comics = new ArrayList<>(byId.values());
        try (Writer w = new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8)) {
            GSON.toJson(d, w);
        }
    }

    public static final class ImportResult {
        public int updated;
        public int added;
        public int skipped;
    }

    private static String titleKey(Comic c) {
        return c.title == null ? "" : c.title.trim().toLowerCase(Locale.ROOT) + "|" + c.pageCount;
    }

    /**
     * Mistura um backup com a biblioteca atual. Casa os quadrinhos pelo caminho do arquivo
     * e, se não achar, por título + número de páginas (serve para trazer o progresso de outro aparelho).
     * Fica com o progresso mais recente e junta marcadores e favoritos.
     */
    public synchronized ImportResult importFrom(File in) throws IOException {
        Data d;
        try (Reader r = new InputStreamReader(new FileInputStream(in), StandardCharsets.UTF_8)) {
            d = GSON.fromJson(r, Data.class);
        } catch (RuntimeException e) {
            throw new IOException("Arquivo de backup inválido", e);
        }
        if (d == null || d.comics == null) throw new IOException("Arquivo de backup vazio ou inválido");

        Map<String, Comic> byTitle = new HashMap<>();
        for (Comic c : byId.values()) if (c.pageCount > 0) byTitle.putIfAbsent(titleKey(c), c);

        ImportResult res = new ImportResult();
        for (Comic ic : d.comics) {
            if (ic == null || ic.id == null) continue;
            Comic target = byId.get(ic.id);
            if (target == null && ic.pageCount > 0) target = byTitle.get(titleKey(ic));
            if (target == null) {
                if (ic.path != null && new File(ic.path).exists()) {
                    byId.put(ic.id, ic);
                    res.added++;
                } else {
                    res.skipped++;
                }
                continue;
            }
            if (ic.lastOpenedAt > target.lastOpenedAt) {
                target.lastPage = ic.lastPage;
                target.lastOpenedAt = ic.lastOpenedAt;
            }
            target.read = target.read || ic.read;
            target.favorite = target.favorite || ic.favorite;
            target.readLater = target.readLater || ic.readLater;
            if (ic.bookmarks != null) {
                for (Integer b : ic.bookmarks) if (b != null && !target.bookmarks.contains(b)) target.bookmarks.add(b);
                Collections.sort(target.bookmarks);
            }
            res.updated++;
        }
        save();
        return res;
    }

    /** Ordem usada na biblioteca: por coleção e depois por título, em ordem natural (Batman 2 antes de Batman 10). */
    static int compareByTitle(Comic a, Comic b) {
        return NaturalOrder.INSTANCE.compare(
                (a.collection == null ? "" : a.collection) + "/" + a.title,
                (b.collection == null ? "" : b.collection) + "/" + b.title);
    }

    /**
     * A próxima edição: o quadrinho que vem depois do atual, na mesma coleção, na ordem da biblioteca.
     *
     * @param skipRead pula as edições já lidas
     * @param usable   quem pode ser aberto (por exemplo, o arquivo ainda existe); null = qualquer um
     * @return a próxima edição, ou null se o atual é o último da coleção
     */
    public static Comic nextInCollection(Collection<Comic> all, Comic current, boolean skipRead,
                                         java.util.function.Predicate<Comic> usable) {
        if (current == null || current.collection == null) return null;
        List<Comic> inCollection = new ArrayList<>();
        for (Comic c : all) {
            if (current.collection.equals(c.collection) && c.pageCount >= 0) inCollection.add(c);
        }
        inCollection.sort(Library::compareByTitle);
        int i = -1;
        for (int k = 0; k < inCollection.size(); k++) {
            if (inCollection.get(k).id.equals(current.id)) { i = k; break; }
        }
        if (i < 0) return null;
        for (int j = i + 1; j < inCollection.size(); j++) {
            Comic c = inCollection.get(j);
            if (skipRead && c.read) continue;
            if (usable != null && !usable.test(c)) continue;
            return c;
        }
        return null;
    }

    /** "Continuar lendo": quadrinhos já abertos e ainda não terminados, do mais recente para o mais antigo. */
    public static List<Comic> recent(Collection<Comic> all, int limit) {
        List<Comic> out = new ArrayList<>();
        for (Comic c : all) if (c.lastOpenedAt > 0 && !c.read && c.pageCount >= 0) out.add(c);
        out.sort((a, b) -> Long.compare(b.lastOpenedAt, a.lastOpenedAt));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    // ------------------------------------------------------------------ busca

    public static List<Comic> query(Collection<Comic> all, Filter filter, String collection, String text, Sort sort) {
        String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        List<Comic> out = new ArrayList<>();
        for (Comic c : all) {
            if (!filter.accepts(c)) continue;
            if (collection != null && !collection.equals(c.collection)) continue;
            if (!q.isEmpty() && !(c.title.toLowerCase(Locale.ROOT).contains(q)
                    || (c.collection != null && c.collection.toLowerCase(Locale.ROOT).contains(q)))) continue;
            out.add(c);
        }
        Comparator<Comic> byTitle = Library::compareByTitle;
        switch (sort) {
            case ADDED: out.sort((a, b) -> Long.compare(b.addedAt, a.addedAt)); break;
            case LAST_OPENED:
                out.sort((a, b) -> Long.compare(b.lastOpenedAt, a.lastOpenedAt));
                break;
            default: out.sort(byTitle);
        }
        return out;
    }
}
