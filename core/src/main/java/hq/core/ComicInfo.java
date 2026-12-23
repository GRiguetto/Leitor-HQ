package hq.core;

import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Dados do arquivo ComicInfo.xml (padrão dos leitores de quadrinhos): série, número, ano, autor. */
public final class ComicInfo {
    public String series, number, title, writer;
    public int year;

    /** @return os dados, ou null se o XML não existe, é inválido ou não tem nada útil. */
    public static ComicInfo parse(byte[] xml) {
        if (xml == null || xml.length == 0) return null;
        // arquivo de terceiros: recusa declarações de entidade/DOCTYPE (proteção contra XML malicioso)
        String head = new String(xml, 0, Math.min(xml.length, 4096), StandardCharsets.UTF_8).toLowerCase();
        if (head.contains("<!doctype") || head.contains("<!entity")) return null;
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) {}
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            Document d = b.parse(new ByteArrayInputStream(xml));
            ComicInfo c = new ComicInfo();
            c.series = text(d, "Series");
            c.number = text(d, "Number");
            c.title = text(d, "Title");
            c.writer = text(d, "Writer");
            String y = text(d, "Year");
            if (y != null) {
                try { c.year = Integer.parseInt(y.trim()); } catch (NumberFormatException ignored) {}
            }
            return c.series == null && c.number == null && c.title == null ? null : c;
        } catch (Exception e) {
            return null;
        }
    }

    private static String text(Document d, String tag) {
        NodeList l = d.getElementsByTagName(tag);
        if (l.getLength() == 0) return null;
        String t = l.item(0).getTextContent();
        if (t == null) return null;
        t = t.trim();
        return t.isEmpty() ? null : t;
    }

    /** "Batman 07" a partir de série e número (número só com dígitos ganha zero à esquerda). */
    public String displayTitle() {
        if (series == null) return null;
        String n = number;
        if (n != null && n.matches("\\d{1,3}")) n = String.format("%02d", Integer.parseInt(n));
        return n != null ? series + " " + n : series;
    }
}
