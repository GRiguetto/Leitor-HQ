package hq.core;

import com.github.junrar.Archive;
import com.github.junrar.exception.RarException;
import com.github.junrar.rarfile.FileHeader;

import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Abre CBZ (zip) e CBR (rar) e entrega as páginas em ordem natural. */
public final class ComicArchive {
    private static final Set<String> IMAGE_EXT =
            new HashSet<>(Arrays.asList("jpg", "jpeg", "png", "gif", "bmp", "webp"));

    public interface Progress { void onProgress(int done, int total); }

    public static final class Info {
        public int pageCount;
        public byte[] cover; // bytes da primeira página (ou null)
        public ComicInfo meta; // dados do ComicInfo.xml (ou null)
    }

    private ComicArchive() {}

    public static boolean isComicFile(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".cbz") || n.endsWith(".cbr");
    }

    public static boolean isImage(String name) {
        return IMAGE_EXT.contains(ext(name));
    }

    public static String ext(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** Muitos .cbr são zip renomeado (e vice-versa): decide pelos primeiros bytes, não pela extensão. */
    private static boolean looksLikeRar(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[4];
            int n = in.read(b);
            return n == 4 && b[0] == 'R' && b[1] == 'a' && b[2] == 'r' && b[3] == '!';
        }
    }

    // ---------------------------------------------------------------- leitores

    private interface Source extends Closeable {
        /** Nomes das imagens, na ordem em que estão dentro do arquivo. */
        List<String> imageNames();
        void copy(int index, OutputStream out) throws IOException;
        /** Bytes do ComicInfo.xml, ou null se não houver. */
        byte[] comicInfo() throws IOException;
    }

    private static Source open(File f) throws IOException {
        if (looksLikeRar(f)) return new RarSource(f);
        return new ZipSource(f);
    }

    private static final int MAX_INFO_BYTES = 1 << 20; // 1 MB: ComicInfo.xml é pequeno

    private static boolean isComicInfo(String name) {
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        return base.equalsIgnoreCase("ComicInfo.xml");
    }

    /** Saída que recusa passar do limite (evita XML gigante). */
    private static final class LimitedOut extends ByteArrayOutputStream {
        @Override public synchronized void write(byte[] b, int off, int len) {
            if (size() + len > MAX_INFO_BYTES) throw new IllegalStateException("ComicInfo.xml grande demais");
            super.write(b, off, len);
        }
        @Override public synchronized void write(int b) {
            if (size() + 1 > MAX_INFO_BYTES) throw new IllegalStateException("ComicInfo.xml grande demais");
            super.write(b);
        }
    }

    private static boolean skip(String name) {
        String n = name.replace('\\', '/');
        String base = n.substring(n.lastIndexOf('/') + 1);
        return n.startsWith("__MACOSX") || n.contains("/__MACOSX/") || base.startsWith(".") || !isImage(base);
    }

    private static final class ZipSource implements Source {
        private final ZipFile zip;
        private final List<ZipEntry> entries = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private ZipEntry infoEntry;

        ZipSource(File f) throws IOException {
            ZipFile z;
            try {
                z = new ZipFile(f, StandardCharsets.UTF_8);
                z.size();
            } catch (IllegalArgumentException e) { // nomes fora do UTF-8
                z = new ZipFile(f, Charset.forName("ISO-8859-1"));
            }
            zip = z;
            for (Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                if (!e.isDirectory() && infoEntry == null && isComicInfo(e.getName())) infoEntry = e;
                if (e.isDirectory() || skip(e.getName())) continue;
                entries.add(e);
                names.add(e.getName());
            }
        }

        @Override public List<String> imageNames() { return names; }

        @Override public void copy(int index, OutputStream out) throws IOException {
            try (InputStream in = zip.getInputStream(entries.get(index))) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }

        @Override public byte[] comicInfo() throws IOException {
            if (infoEntry == null) return null;
            LimitedOut out = new LimitedOut();
            try (InputStream in = zip.getInputStream(infoEntry)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } catch (IllegalStateException tooBig) {
                return null;
            }
            return out.toByteArray();
        }

        @Override public void close() throws IOException { zip.close(); }
    }

    private static final class RarSource implements Source {
        private final Archive rar;
        private final List<FileHeader> headers = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private FileHeader infoHeader;

        RarSource(File f) throws IOException {
            try {
                rar = new Archive(f);
            } catch (RarException e) {
                throw new IOException("Não consegui abrir o CBR: " + e.getMessage(), e);
            }
            for (FileHeader h : rar.getFileHeaders()) {
                if (h.isDirectory()) continue;
                String name = h.getFileName();
                if (name != null && infoHeader == null && isComicInfo(name)) infoHeader = h;
                if (name == null || skip(name)) continue;
                headers.add(h);
                names.add(name);
            }
        }

        @Override public List<String> imageNames() { return names; }

        @Override public void copy(int index, OutputStream out) throws IOException {
            try {
                rar.extractFile(headers.get(index), out);
            } catch (RarException e) {
                throw new IOException("Erro ao descompactar página: " + e.getMessage(), e);
            }
        }

        @Override public byte[] comicInfo() {
            if (infoHeader == null) return null;
            try {
                LimitedOut out = new LimitedOut();
                rar.extractFile(infoHeader, out);
                return out.toByteArray();
            } catch (Exception | LinkageError e) {
                return null;   // RAR "sólido" fora de ordem ou arquivo grande: segue sem metadados
            }
        }

        @Override public void close() throws IOException { rar.close(); }
    }

    // ------------------------------------------------------------------- API

    private static List<Integer> naturalOrder(List<String> names) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) order.add(i);
        order.sort((a, b) -> NaturalOrder.INSTANCE.compare(names.get(a), names.get(b)));
        return order;
    }

    /** Conta as páginas e pega a capa (primeira página) abrindo o arquivo uma vez só. */
    public static Info inspect(File f) throws IOException {
        try (Source s = open(f)) {
            List<String> names = s.imageNames();
            Info info = new Info();
            info.pageCount = names.size();
            if (!names.isEmpty()) {
                int first = naturalOrder(names).get(0);
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                try {
                    s.copy(first, bos);
                    info.cover = bos.toByteArray();
                } catch (IOException e) {
                    info.cover = null; // sem capa, mas o quadrinho continua válido
                }
            }
            try { info.meta = ComicInfo.parse(s.comicInfo()); } catch (IOException | RuntimeException ignored) {}
            return info;
        }
    }

    /** Lê só o ComicInfo.xml (rápido). Devolve null se não houver ou der erro. */
    public static ComicInfo readMetadata(File f) {
        try (Source s = open(f)) {
            return ComicInfo.parse(s.comicInfo());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Descompacta todas as páginas em destDir como 00001.jpg, 00002.png, ...
     * (nome só com número: evita qualquer problema de caminho malicioso dentro do arquivo).
     */
    public static List<File> extractAll(File f, File destDir, Progress progress) throws IOException {
        try (Source s = open(f)) {
            List<String> names = s.imageNames();
            int n = names.size();
            if (n == 0) throw new IOException("Nenhuma imagem encontrada em " + f.getName());
            if (!destDir.isDirectory() && !destDir.mkdirs()) throw new IOException("Não consegui criar " + destDir);

            // 1) extrai na ordem do arquivo (RAR "sólido" exige ordem sequencial)
            File[] tmp = new File[n];
            for (int i = 0; i < n; i++) {
                tmp[i] = new File(destDir, ".t" + i);
                try (OutputStream out = new BufferedOutputStream(new FileOutputStream(tmp[i]))) {
                    s.copy(i, out);
                }
                if (progress != null) progress.onProgress(i + 1, n);
            }
            // 2) renomeia na ordem natural das páginas
            List<Integer> order = naturalOrder(names);
            List<File> pages = new ArrayList<>(n);
            for (int k = 0; k < n; k++) {
                int src = order.get(k);
                File dst = new File(destDir, String.format(Locale.ROOT, "%05d.%s", k + 1, ext(names.get(src))));
                Files.move(tmp[src].toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING);
                pages.add(dst);
            }
            return pages;
        }
    }
}
