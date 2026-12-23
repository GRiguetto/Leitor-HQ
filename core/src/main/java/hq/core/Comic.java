package hq.core;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Um quadrinho da biblioteca. Campos públicos para o Gson salvar direto em JSON. */
public class Comic {
    public enum Status {
        UNREAD("Não lido"), READING("Lendo"), READ("Lido");
        public final String label;
        Status(String label) { this.label = label; }
    }

    public String id;
    public String path;
    public String title;
    public String collection;
    /** 0 = ainda não indexado, -1 = arquivo ilegível. */
    public int pageCount;
    /** Página (começando em 0) onde parou. */
    public int lastPage;
    public boolean read;
    public boolean favorite;
    /** Lista "Ler depois". */
    public boolean readLater;
    public boolean hasCover;
    public long addedAt;
    public long lastOpenedAt;
    public long size;
    /** Tempo total de leitura, em segundos (só enquanto o leitor está aberto). */
    public long readSeconds;
    /** Dados do ComicInfo.xml (se o arquivo tiver). */
    public String series, number, writer;
    public int year;
    /** Já tentamos ler o ComicInfo.xml deste quadrinho. */
    public boolean metaChecked;
    public List<Integer> bookmarks = new ArrayList<>();

    public File file() { return new File(path); }

    public Status status() {
        if (read) return Status.READ;
        if (lastPage > 0) return Status.READING;
        return Status.UNREAD;
    }

    public int progressPercent() {
        if (read) return 100;
        if (pageCount <= 0 || lastPage <= 0) return 0;
        return Math.min(100, (lastPage + 1) * 100 / pageCount);
    }

    public boolean isBookmarked(int page) { return bookmarks != null && bookmarks.contains(page); }

    /** @return true se a página ficou salva, false se foi removida. */
    public boolean toggleBookmark(int page) {
        if (bookmarks == null) bookmarks = new ArrayList<>();
        Integer p = page;
        if (bookmarks.remove(p)) return false;
        bookmarks.add(p);
        java.util.Collections.sort(bookmarks);
        return true;
    }

    public void markRead(boolean value) {
        read = value;
        if (!value) lastPage = 0;
        else if (pageCount > 0) lastPage = pageCount - 1;
    }
}
