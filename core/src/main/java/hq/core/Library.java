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


    /**
     * Guarda os dados do ComicInfo.xml no quadrinho e, se pedido, usa série e número como título e a série como coleção.
     * Título e coleção que o usuário mudou na mão nunca são trocados.
     */
    public synchronized void applyMetadata(Comic c, ComicInfo m, boolean organize) {
        c.metaChecked = true;
        if (m == null) return;
        c.series = m.series;
        c.number = m.number;
        c.year = m.year;
        c.writer = m.writer;
        if (!organize || m.series == null) return;
        String title = m.displayTitle();
        if (title != null && Objects.equals(c.title, prettyTitle(new File(c.path).getName()))) c.title = title;
        if (Objects.equals(c.collection, parentName(c.path))) c.collection = m.series;
    }

    /** Quadrinhos ainda sem leitura do ComicInfo.xml (já indexados, não ilegíveis). */
    public synchronized List<Comic> needMetadata() {
        List<Comic> out = new ArrayList<>();
        for (Comic c : byId.values()) if (c.pageCount > 0 && !c.metaChecked) out.add(c);
        return out;
    }

    /** Reaplica os dados do ComicInfo já guardados (sem reabrir arquivos). @return quantos mudaram de título ou coleção. */
    public synchronized int organizeFromMetadata() {
        int changed = 0;
        for (Comic c : byId.values()) {
            if (c.series == null) continue;
            String t = c.title, col = c.collection;
            ComicInfo m = new ComicInfo();
            m.series = c.series;
            m.number = c.number;
            applyMetadata(c, m, true);
            if (!Objects.equals(t, c.title) || !Objects.equals(col, c.collection)) changed++;
        }
        if (changed > 0) save();
        return changed;
    }

    // --------------------------------------------------------- sincronização

    private static String safeId(String deviceId) {
        String s = deviceId == null ? "" : deviceId.replaceAll("[^A-Za-z0-9-]", "");
        return s.isEmpty() ? "aparelho" : s;
    }

    /**
     * Sincroniza o progresso com uma pasta compartilhada (Syncthing, Google Drive, Nextcloud…): lê os arquivos
     * dos outros aparelhos, junta com a biblioteca daqui e grava o arquivo deste aparelho.
     * Arquivo ainda sendo copiado ou inválido é ignorado (entra na próxima).
     */
    public ImportResult syncWithFolder(File dir, String deviceId) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Não consegui criar a pasta " + dir);
        String mine = "leitor-hq-" + safeId(deviceId) + ".json";
        ImportResult total = new ImportResult();
        File[] others = dir.listFiles((d, n) -> n.startsWith("leitor-hq-") && n.endsWith(".json") && !n.equals(mine));
        if (others != null) {
            Arrays.sort(others, Comparator.comparing(File::getName));
            for (File f : others) {
                try {
                    ImportResult r = importFrom(f);
                    total.updated += r.updated;
                    total.added += r.added;
                    total.skipped += r.skipped;
                } catch (IOException ignored) {
                    // arquivo incompleto ou inválido: tenta de novo na próxima sincronização
                }
            }
        }
        exportTo(new File(dir, mine));
        return total;
    }

    private int lastMoved;

    /** Quantos quadrinhos movidos ou renomeados a última varredura reconheceu (e cujo progresso foi mantido). */
    public synchronized int lastMoved() { return lastMoved; }

    private static boolean sameFileName(Comic a, Comic b) {
        return new File(a.path).getName().equalsIgnoreCase(new File(b.path).getName());
    }

    /** O quadrinho "sumido" que corresponde a este "novo": mesmo tamanho de arquivo, sem ambiguidade. */
    private static Comic findMovedMatch(Comic n, List<Comic> newOnes, List<Comic> missing) {
        if (n.size <= 0) return null;
        List<Comic> cand = new ArrayList<>();
        for (Comic m : missing) if (m.size == n.size) cand.add(m);
        if (cand.isEmpty()) return null;
        int sameSizeNew = 0;
        for (Comic o : newOnes) if (o.size == n.size) sameSizeNew++;
        if (cand.size() == 1 && sameSizeNew == 1) return cand.get(0);
        List<Comic> byName = new ArrayList<>();
        for (Comic m : cand) if (sameFileName(n, m)) byName.add(m);   // desempata pelo nome do arquivo
        return byName.size() == 1 ? byName.get(0) : null;
    }

    private static String parentName(String path) {
        File parent = new File(path).getParentFile();
        return parent != null && parent.getName().length() > 0 ? parent.getName() : "Sem coleção";
    }

    /** Leva o progresso do quadrinho antigo para o novo. Título e coleção só vão se o usuário tinha mudado. */
    private static void transferProgress(Comic from, Comic to) {
        to.lastPage = from.lastPage;
        to.lastOpenedAt = from.lastOpenedAt;
        to.read = from.read;
        to.favorite = from.favorite;
        to.readLater = from.readLater;
        to.bookmarks = new ArrayList<>(from.bookmarks == null ? Collections.<Integer>emptyList() : from.bookmarks);
        to.readSeconds = from.readSeconds;
        to.addedAt = from.addedAt;
        if (!prettyTitle(new File(from.path).getName()).equals(from.title)) to.title = from.title;
        if (!parentName(from.path).equals(from.collection)) to.collection = from.collection;
    }

    /** Junta o progresso de "src" em "target": fica o mais recente e somam marcadores e favoritos. */
    private static void mergeProgress(Comic target, Comic src) {
        if (src.lastOpenedAt > target.lastOpenedAt) {
            target.lastPage = src.lastPage;
            target.lastOpenedAt = src.lastOpenedAt;
        }
        target.read = target.read || src.read;
        target.favorite = target.favorite || src.favorite;
        target.readLater = target.readLater || src.readLater;
        target.readSeconds = Math.max(target.readSeconds, src.readSeconds);
        if (src.bookmarks != null) {
            if (target.bookmarks == null) target.bookmarks = new ArrayList<>();
            for (Integer b : src.bookmarks) if (b != null && !target.bookmarks.contains(b)) target.bookmarks.add(b);
            Collections.sort(target.bookmarks);
        }
    }

    // ------------------------------------------------------------- duplicados

    /** Grupos de quadrinhos com o mesmo tamanho de arquivo e o mesmo número de páginas (cópias do mesmo arquivo). */
    public static List<List<Comic>> findDuplicates(Collection<Comic> all) {
        Map<String, List<Comic>> groups = new LinkedHashMap<>();
        for (Comic c : all) {
            if (c.size <= 0 || c.pageCount <= 0) continue;
            groups.computeIfAbsent(c.size + "|" + c.pageCount, k -> new ArrayList<>()).add(c);
        }
        List<List<Comic>> out = new ArrayList<>();
        for (List<Comic> g : groups.values()) {
            if (g.size() < 2) continue;
            g.sort(Library::compareByTitle);
            out.add(g);
        }
        return out;
    }

    /** Qual cópia manter: a lida mais recentemente; empatando, a que entrou primeiro na biblioteca. */
    public static Comic pickToKeep(List<Comic> group) {
        Comic best = group.get(0);
        for (Comic c : group) {
            if (c.lastOpenedAt > best.lastOpenedAt
                    || (c.lastOpenedAt == best.lastOpenedAt && c.addedAt < best.addedAt)) best = c;
        }
        return best;
    }

    /** Tira da biblioteca as cópias extras (não apaga arquivos). O progresso delas é juntado à cópia mantida. */
    public synchronized int removeExtraCopies(List<List<Comic>> groups) {
        int removed = 0;
        for (List<Comic> g : groups) {
            Comic keep = pickToKeep(g);
            for (Comic c : g) {
                if (c == keep) continue;
                mergeProgress(keep, c);
                if (byId.remove(c.id) != null) removed++;
            }
        }
        save();
        return removed;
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
            List<Comic> newOnes = new ArrayList<>();
            for (File f : found) {
                String id = idFor(f);
                seen.add(id);
                if (byId.containsKey(id)) continue;
                Comic c = newComic(f);
                byId.put(id, c);
                newOnes.add(c);
                added++;
            }
            // quem sumiu (só dentro das pastas varridas)
            List<Comic> missing = new ArrayList<>();
            for (Comic c : byId.values()) {
                if (seen.contains(c.id) || new File(c.path).exists()) continue;
                for (File root : scanned) {
                    if (c.path.startsWith(root.getAbsolutePath())) { missing.add(c); break; }
                }
            }
            // arquivo movido ou renomeado: o "novo" é o "sumido" com outro caminho; leva o progresso junto
            int moved = 0;
            for (Comic n : newOnes) {
                Comic match = findMovedMatch(n, newOnes, missing);
                if (match != null) {
                    transferProgress(match, n);
                    missing.remove(match);
                    byId.remove(match.id);   // o antigo foi substituído pelo novo
                    moved++;
                }
            }
            for (Comic m : missing) byId.remove(m.id);
            lastMoved = moved;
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
            mergeProgress(target, ic);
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
