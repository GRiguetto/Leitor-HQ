package hq.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComicArchiveTest {
    @TempDir File tmp;

    @Test
    void contaSoImagensEIgnoraLixo() throws IOException {
        File f = TestFiles.cbz(tmp, "a.cbz", "p1.jpg", "p2.png", "notas.txt", "__MACOSX/p1.jpg", ".oculto.jpg", "pasta/");
        ComicArchive.Info info = ComicArchive.inspect(f);
        assertEquals(2, info.pageCount);
        assertTrue(info.cover != null && info.cover.length > 0);
    }

    @Test
    void extraiNaOrdemNaturalComNomesNumerados() throws IOException {
        File f = TestFiles.cbz(tmp, "a.cbz", "p10.jpg", "p2.jpg", "p1.jpg");
        List<File> pages = ComicArchive.extractAll(f, new File(tmp, "out"), null);
        assertEquals(3, pages.size());
        assertEquals("00001.jpg", pages.get(0).getName());
        assertEquals("conteudo de p1.jpg", new String(Files.readAllBytes(pages.get(0).toPath()), "UTF-8"));
        assertEquals("conteudo de p2.jpg", new String(Files.readAllBytes(pages.get(1).toPath()), "UTF-8"));
        assertEquals("conteudo de p10.jpg", new String(Files.readAllBytes(pages.get(2).toPath()), "UTF-8"));
    }

    @Test
    void cbrQueEhZipRenomeadoAbre() throws IOException {
        File zip = TestFiles.cbz(tmp, "x.cbz", "p1.jpg");
        File cbr = new File(tmp, "x.cbr");
        assertTrue(zip.renameTo(cbr));
        assertEquals(1, ComicArchive.inspect(cbr).pageCount);
    }

    @Test
    void arquivoSemImagemDaErro() throws IOException {
        File f = TestFiles.cbz(tmp, "vazio.cbz", "leiame.txt");
        assertThrows(IOException.class, () -> ComicArchive.extractAll(f, new File(tmp, "o"), null));
    }

    @Test
    void reconheceExtensoes() {
        assertTrue(ComicArchive.isComicFile("A.CBR"));
        assertTrue(ComicArchive.isComicFile("b.cbz"));
        assertTrue(!ComicArchive.isComicFile("c.zip"));
    }
}
