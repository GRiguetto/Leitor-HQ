package hq.core;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Cria quadrinhos de mentira para os testes. */
final class TestFiles {
    private TestFiles() {}

    /** Cria um .cbz com imagens de mentira e um ComicInfo.xml de verdade. */
    static File cbzWithInfo(File dir, String name, String xml, String... images) throws IOException {
        dir.mkdirs();
        File f = new File(dir, name);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            z.putNextEntry(new ZipEntry("ComicInfo.xml"));
            z.write(xml.getBytes("UTF-8"));
            z.closeEntry();
            for (String e : images) {
                z.putNextEntry(new ZipEntry(e));
                z.write(("conteudo de " + e).getBytes("UTF-8"));
                z.closeEntry();
            }
        }
        return f;
    }

    /** Cria um .cbz com as entradas dadas (o conteúdo é só um texto qualquer: o núcleo não decodifica imagem). */
    static File cbz(File dir, String name, String... entries) throws IOException {
        dir.mkdirs();
        File f = new File(dir, name);
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(f))) {
            for (String e : entries) {
                z.putNextEntry(new ZipEntry(e));
                z.write(("conteudo de " + e).getBytes("UTF-8"));
                z.closeEntry();
            }
        }
        return f;
    }
}
