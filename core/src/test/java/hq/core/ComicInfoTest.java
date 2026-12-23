package hq.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ComicInfoTest {
    @TempDir File tmp;

    static final String XML = "<?xml version=\"1.0\"?><ComicInfo><Series>Batman</Series><Number>7</Number>"
            + "<Title>Silêncio</Title><Year>2003</Year><Writer>Jeph Loeb</Writer></ComicInfo>";

    @Test
    void leOsCamposDoXml() {
        ComicInfo m = ComicInfo.parse(XML.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertNotNull(m);
        assertEquals("Batman", m.series);
        assertEquals("7", m.number);
        assertEquals("Silêncio", m.title);
        assertEquals(2003, m.year);
        assertEquals("Jeph Loeb", m.writer);
        assertEquals("Batman 07", m.displayTitle());
    }

    @Test
    void numeroNaoNumericoFicaComoEstaEsemNumeroUsaSoASerie() {
        ComicInfo m = new ComicInfo();
        m.series = "Saga";
        m.number = "12.5";
        assertEquals("Saga 12.5", m.displayTitle());
        m.number = null;
        assertEquals("Saga", m.displayTitle());
        m.series = null;
        assertNull(m.displayTitle());
    }

    @Test
    void recusaXmlInvalidoVazioOuComDoctype() {
        assertNull(ComicInfo.parse(null));
        assertNull(ComicInfo.parse(new byte[0]));
        assertNull(ComicInfo.parse("isto nao e xml".getBytes()));
        assertNull(ComicInfo.parse("<ComicInfo><Series>x</Series></ComicInfo".getBytes()));
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE a [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
                + "<ComicInfo><Series>&x;</Series></ComicInfo>";
        assertNull(ComicInfo.parse(xxe.getBytes()));
        assertNull(ComicInfo.parse("<ComicInfo><Year>2000</Year></ComicInfo>".getBytes())); // sem nada útil
    }

    @Test
    void inspectELeituraRapidaEncontramOComicInfoDentroDoArquivo() throws IOException {
        File f = TestFiles.cbzWithInfo(new File(tmp, "hq"), "qualquer_nome.cbz", XML, "1.jpg", "2.jpg");
        ComicArchive.Info info = ComicArchive.inspect(f);
        assertEquals(2, info.pageCount);                 // o XML não conta como página
        assertNotNull(info.meta);
        assertEquals("Batman", info.meta.series);
        assertEquals("Batman", ComicArchive.readMetadata(f).series);
        assertNull(ComicArchive.readMetadata(TestFiles.cbz(new File(tmp, "hq"), "sem.cbz", "1.jpg")));
    }

    @Test
    void metadadosOrganizamSoOQueOUsuarioNaoMudou() throws IOException {
        File f = TestFiles.cbzWithInfo(new File(tmp, "pasta_qualquer"), "arquivo_xyz.cbz", XML, "1.jpg");
        Library lib = new Library(new File(tmp, "data/library.json"));
        lib.scan(Collections.singletonList(new File(tmp, "pasta_qualquer")), null);
        Comic c = lib.all().get(0);
        assertEquals("arquivo xyz", c.title);
        assertEquals("pasta_qualquer", c.collection);

        lib.applyMetadata(c, ComicArchive.readMetadata(f), true);
        assertTrue(c.metaChecked);
        assertEquals("Batman 07", c.title);          // título e coleção padrão foram trocados
        assertEquals("Batman", c.collection);
        assertEquals(2003, c.year);
        assertEquals("Batman", c.series);

        // título que o usuário escolheu não é sobrescrito
        c.title = "Meu título";
        c.collection = "Minha coleção";
        lib.applyMetadata(c, ComicArchive.readMetadata(f), true);
        assertEquals("Meu título", c.title);
        assertEquals("Minha coleção", c.collection);
    }

    @Test
    void organizarSemMudarNadaQuandoDesligadoEDepoisPeloBotao() throws IOException {
        File f = TestFiles.cbzWithInfo(new File(tmp, "x"), "a.cbz", XML, "1.jpg");
        Library lib = new Library(new File(tmp, "data/library.json"));
        lib.scan(Collections.singletonList(new File(tmp, "x")), null);
        Comic c = lib.all().get(0);
        c.pageCount = 1;
        lib.applyMetadata(c, ComicArchive.readMetadata(f), false);   // só guarda os dados
        assertEquals("a", c.title);
        assertEquals(0, lib.needMetadata().size());
        assertEquals(1, lib.organizeFromMetadata());                 // ação "Organizar pelo ComicInfo"
        assertEquals("Batman 07", c.title);
        assertEquals("Batman", c.collection);
        assertEquals(0, lib.organizeFromMetadata());                 // já organizado: nada muda
    }
}
