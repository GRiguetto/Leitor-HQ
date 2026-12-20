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
        ALL("Todos"), UNREAD("Não lidos"), READING("Lendo"), READ("Lidos"), FAVORITES("Favoritos");
        public final String label;
        Filter(String label) { this.label = label; }
        public boolean accepts(Comic c) {
            switch (this) {
                case UNREAD: return c.status() == Comic.Status.UNREAD;
                case READING: return c.status() == Comic.Status.READING;
                case READ: return c.status() == Comic.Status.READ;
                case FAVORITES: return c.favorite;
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
                Comic c = new Comic();
                c.id = id;
                c.path = f.getAbsolutePath();
                c.title = prettyTitle(f.getName());
                File parent = f.getParentFile();
                c.collection = parent != null && parent.getName().length() > 0 ? parent.getName() : "Sem coleção";
                c.addedAt = System.currentTimeMillis();
                c.size = f.length();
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
        Comparator<Comic> byTitle = (a, b) -> NaturalOrder.INSTANCE.compare(
                (a.collection == null ? "" : a.collection) + "/" + a.title,
                (b.collection == null ? "" : b.collection) + "/" + b.title);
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
