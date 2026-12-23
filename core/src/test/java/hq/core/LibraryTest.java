package hq.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LibraryTest {
    @TempDir File tmp;

    private Library newLib() { return new Library(new File(tmp, "data/library.json")); }

    @Test
    void escaneiaPastasESubpastasEUsaAPastaComoColecao() throws IOException {
        TestFiles.cbz(new File(tmp, "hq/Batman"), "Batman_01.cbz", "1.jpg");
        TestFiles.cbz(new File(tmp, "hq/Batman/extras"), "Especial.cbz", "1.jpg");
        Library lib = newLib();
        assertEquals(2, lib.scan(Collections.singletonList(new File(tmp, "hq")), null));
        assertEquals(0, lib.scan(Collections.singletonList(new File(tmp, "hq")), null)); // não duplica
        Comic c = lib.all().stream().filter(x -> x.title.equals("Batman 01")).findFirst().orElse(null);
        assertNotNull(c);
        assertEquals("Batman", c.collection);
    }

    @Test
    void addFileAdicionaUmArquivoEReaproveitaOQueJaExiste() throws IOException {
        File f = TestFiles.cbz(new File(tmp, "soltos"), "Solto_03.cbz", "1.jpg");
        Library lib = newLib();
        Comic c = lib.addFile(f);
        assertNotNull(c);
        assertEquals("Solto 03", c.title);
        assertEquals("soltos", c.collection);
        c.lastPage = 5;

        Comic again = lib.addFile(f);                 // mesmo arquivo: não duplica e mantém o progresso
        assertEquals(1, lib.all().size());
        assertEquals(5, again.lastPage);

        lib.scan(Collections.singletonList(new File(tmp, "soltos")), null);  // escanear também não duplica
        assertEquals(1, lib.all().size());
    }

    @Test
    void addFileRecusaArquivoQueNaoEhQuadrinho() throws IOException {
        File txt = new File(tmp, "leiame.txt");
        Files.write(txt.toPath(), "oi".getBytes("UTF-8"));
        Library lib = newLib();
        assertEquals(null, lib.addFile(txt));
        assertEquals(null, lib.addFile(new File(tmp, "nao-existe.cbz")));
        assertEquals(0, lib.all().size());
    }

    @Test
    void salvaERecarregaProgressoEMarcadores() throws IOException {
        TestFiles.cbz(new File(tmp, "hq"), "a.cbz", "1.jpg");
        Library lib = newLib();
        lib.scan(Collections.singletonList(new File(tmp, "hq")), null);
        Comic c = lib.all().get(0);
        c.pageCount = 10;
        c.lastPage = 4;
        c.favorite = true;
        c.readLater = true;
        c.toggleBookmark(7);
        lib.save();

        Library lib2 = Library.load(new File(tmp, "data/library.json"));
        Comic c2 = lib2.get(c.id);
        assertEquals(4, c2.lastPage);
        assertTrue(c2.favorite && c2.readLater);
        assertEquals(Collections.singletonList(7), c2.bookmarks);
        assertEquals(Comic.Status.READING, c2.status());
    }

    @Test
    void removeQuemSumiuDasPastasEscaneadas() throws IOException {
        File f = TestFiles.cbz(new File(tmp, "hq"), "a.cbz", "1.jpg");
        Library lib = newLib();
        lib.scan(Collections.singletonList(new File(tmp, "hq")), null);
        assertEquals(1, lib.all().size());
        assertTrue(f.delete());
        lib.scan(Collections.singletonList(new File(tmp, "hq")), null);
        assertEquals(0, lib.all().size());
    }

    @Test
    void filtrosBuscaEOrdenacao() {
        Library lib = newLib();
        Comic a = comic("a", "Alfa 2", "X");
        Comic b = comic("b", "Alfa 10", "X");
        Comic c = comic("c", "Beta", "Y");
        b.markRead(true);
        c.favorite = true;
        a.readLater = true;
        List<Comic> all = java.util.Arrays.asList(a, b, c);

        assertEquals(1, Library.query(all, Library.Filter.READ, null, "", Library.Sort.TITLE).size());
        assertEquals(2, Library.query(all, Library.Filter.UNREAD, null, "", Library.Sort.TITLE).size());
        assertEquals("Beta", Library.query(all, Library.Filter.FAVORITES, null, "", Library.Sort.TITLE).get(0).title);
        assertEquals("Alfa 2", Library.query(all, Library.Filter.READ_LATER, null, "", Library.Sort.TITLE).get(0).title);
        assertEquals(2, Library.query(all, Library.Filter.ALL, "X", "", Library.Sort.TITLE).size());
        assertEquals(1, Library.query(all, Library.Filter.ALL, null, "beta", Library.Sort.TITLE).size());
        // ordem natural: "Alfa 2" antes de "Alfa 10" (dentro da coleção X)
        assertEquals("Alfa 2", Library.query(all, Library.Filter.ALL, "X", "", Library.Sort.TITLE).get(0).title);
    }

    @Test
    void continuarLendoMostraSoOsComecadosENaoTerminadosEmOrdemRecente() {
        Comic a = comic("a", "A", "X");
        Comic b = comic("b", "B", "X");
        Comic c = comic("c", "C", "X");
        Comic d = comic("d", "D", "X");
        a.lastOpenedAt = 100;
        b.lastOpenedAt = 300;
        c.lastOpenedAt = 200;
        c.markRead(true);       // terminado: não entra
        // d nunca foi aberto: não entra
        List<Comic> r = Library.recent(java.util.Arrays.asList(a, b, c, d), 10);
        assertEquals(2, r.size());
        assertEquals("B", r.get(0).title);
        assertEquals(1, Library.recent(java.util.Arrays.asList(a, b), 1).size());
    }

    @Test
    void proximaEdicaoSegueAOrdemNaturalDentroDaColecao() {
        Comic b2 = comic("b2", "Batman 2", "Batman");
        Comic b10 = comic("b10", "Batman 10", "Batman");
        Comic b1 = comic("b1", "Batman 1", "Batman");
        Comic s1 = comic("s1", "Superman 1", "Superman");
        List<Comic> all = java.util.Arrays.asList(b10, s1, b2, b1);

        assertEquals("b2", Library.nextInCollection(all, b1, false, null).id);
        assertEquals("b10", Library.nextInCollection(all, b2, false, null).id);  // 10 vem depois do 2
        assertEquals(null, Library.nextInCollection(all, b10, false, null));      // último da coleção
        assertEquals(null, Library.nextInCollection(all, s1, false, null));       // outra coleção não entra
    }

    @Test
    void proximaEdicaoPodePularLidasEArquivosInutilizaveis() {
        Comic a = comic("a", "HQ 1", "X");
        Comic b = comic("b", "HQ 2", "X");
        Comic c = comic("c", "HQ 3", "X");
        Comic d = comic("d", "HQ 4", "X");
        b.markRead(true);
        c.pageCount = -1;                                   // ilegível: nunca é sugerido
        List<Comic> all = java.util.Arrays.asList(a, b, c, d);

        assertEquals("b", Library.nextInCollection(all, a, false, null).id);
        assertEquals("d", Library.nextInCollection(all, a, true, null).id);            // pulou a lida e a ilegível
        assertEquals("d", Library.nextInCollection(all, a, false, x -> !x.id.equals("b")).id);
        assertEquals(null, Library.nextInCollection(all, d, true, null));
    }

    @Test
    void arquivoMovidoMantemOProgresso() throws IOException {
        File a = TestFiles.cbz(new File(tmp, "hq/antigo"), "Batman_01.cbz", "1.jpg", "2.jpg");
        Library lib = newLib();
        File root = new File(tmp, "hq");
        lib.scan(Collections.singletonList(root), null);
        Comic c = lib.all().get(0);
        c.lastPage = 7;
        c.favorite = true;
        c.toggleBookmark(3);
        c.readSeconds = 600;
        c.title = "Meu título";               // o usuário tinha renomeado

        File novo = new File(tmp, "hq/novo");
        assertTrue(novo.mkdirs());
        assertTrue(a.renameTo(new File(novo, "Batman_01.cbz")));   // mesmo arquivo, outra pasta

        lib.scan(Collections.singletonList(root), null);
        assertEquals(1, lib.lastMoved());
        assertEquals(1, lib.all().size());
        Comic n = lib.all().get(0);
        assertEquals(7, n.lastPage);
        assertTrue(n.favorite);
        assertEquals(Collections.singletonList(3), n.bookmarks);
        assertEquals(600, n.readSeconds);
        assertEquals("Meu título", n.title);       // título personalizado vai junto
        assertEquals("novo", n.collection);        // coleção padrão acompanha a nova pasta
    }

    @Test
    void arquivoRenomeadoTambemEReconhecido() throws IOException {
        File a = TestFiles.cbz(new File(tmp, "hq"), "velho.cbz", "1.jpg");
        Library lib = newLib();
        File root = new File(tmp, "hq");
        lib.scan(Collections.singletonList(root), null);
        lib.all().get(0).lastPage = 4;
        assertTrue(a.renameTo(new File(root, "novo_nome.cbz")));
        lib.scan(Collections.singletonList(root), null);
        assertEquals(1, lib.lastMoved());
        assertEquals(4, lib.all().get(0).lastPage);
        assertEquals("novo nome", lib.all().get(0).title);
    }

    @Test
    void movidoAmbiguoNaoCasaPorEngano() throws IOException {
        // dois arquivos idênticos (mesmo tamanho) somem e dois novos idênticos aparecem, com nomes diferentes
        File a = TestFiles.cbz(new File(tmp, "hq/a"), "x.cbz", "1.jpg");
        File b = TestFiles.cbz(new File(tmp, "hq/b"), "y.cbz", "1.jpg");
        Library lib = newLib();
        File root = new File(tmp, "hq");
        lib.scan(Collections.singletonList(root), null);
        for (Comic c : lib.all()) c.lastPage = 9;
        assertTrue(a.delete());
        assertTrue(b.delete());
        TestFiles.cbz(new File(tmp, "hq/c"), "m.cbz", "1.jpg");
        TestFiles.cbz(new File(tmp, "hq/d"), "n.cbz", "1.jpg");
        lib.scan(Collections.singletonList(root), null);
        assertEquals(0, lib.lastMoved());
        for (Comic c : lib.all()) assertEquals(0, c.lastPage);
    }

    @Test
    void achaDuplicadosERemoveAsCopiasExtrasJuntandoProgresso() {
        Comic a = comic("a", "HQ 1", "X");
        Comic b = comic("b", "HQ 1 (cópia)", "Y");
        Comic c = comic("c", "Outro", "X");
        a.size = 1000; a.pageCount = 20; a.addedAt = 1;
        b.size = 1000; b.pageCount = 20; b.addedAt = 2; b.lastOpenedAt = 50; b.lastPage = 12; b.favorite = true;
        c.size = 1000; c.pageCount = 30;                   // mesmo tamanho, outro número de páginas: não é duplicado
        Library lib = newLib();
        lib.putForTest(a); lib.putForTest(b); lib.putForTest(c);

        List<List<Comic>> groups = Library.findDuplicates(lib.all());
        assertEquals(1, groups.size());
        assertEquals(2, groups.get(0).size());
        assertEquals("b", Library.pickToKeep(groups.get(0)).id);   // a lida mais recentemente

        assertEquals(1, lib.removeExtraCopies(groups));
        assertEquals(2, lib.all().size());
        assertEquals(12, lib.get("b").lastPage);
        assertEquals(null, lib.get("a"));
    }

    @Test
    void estatisticasContamLidosLendoEPaginas() {
        Comic a = comic("a", "A", "Batman");
        Comic b = comic("b", "B", "Batman");
        Comic c = comic("c", "C", "Super");
        Comic d = comic("d", "D", "Super");
        a.pageCount = 10; a.markRead(true); a.readSeconds = 3600;
        b.pageCount = 20; b.lastPage = 4;                  // lendo: 5 páginas
        c.pageCount = 30;                                  // não lido
        d.pageCount = -1;                                  // ilegível: fora
        c.favorite = true;
        b.readLater = true;
        ReadingStats s = ReadingStats.of(java.util.Arrays.asList(a, b, c, d));
        assertEquals(3, s.total);
        assertEquals(1, s.read);
        assertEquals(1, s.reading);
        assertEquals(1, s.unread);
        assertEquals(1, s.unreadable);
        assertEquals(15, s.pagesRead);                     // 10 do lido + 5 do que está lendo
        assertEquals(60, s.totalPages);
        assertEquals(1, s.favorites);
        assertEquals(1, s.readLater);
        assertEquals("1 h 0 min", ReadingStats.duration(3600));
        assertEquals("12 min", ReadingStats.duration(12 * 60 + 30));
        assertEquals("ainda sem registro", ReadingStats.duration(0));
        assertTrue(s.toText().contains("Batman: 1"));
    }

    @Test
    void sincronizaProgressoEntreDoisAparelhosPorPastaCompartilhada() throws IOException {
        File shared = new File(tmp, "sync");
        // mesmo quadrinho nos dois aparelhos, em caminhos diferentes
        Library notebook = new Library(new File(tmp, "n/library.json"));
        Comic cn = comic("n1", "Batman 01", "Batman");
        cn.pageCount = 20; cn.lastPage = 8; cn.lastOpenedAt = 100; cn.favorite = true;
        notebook.putForTest(cn);
        Library celular = new Library(new File(tmp, "c/library.json"));
        Comic cc = comic("c1", "Batman 01", "Batman");
        cc.pageCount = 20;
        celular.putForTest(cc);

        notebook.syncWithFolder(shared, "notebook");      // publica o progresso do notebook
        Library.ImportResult r = celular.syncWithFolder(shared, "celular");
        assertEquals(1, r.updated);
        assertEquals(8, celular.get("c1").lastPage);
        assertTrue(celular.get("c1").favorite);

        // o celular lê mais; na próxima rodada o notebook recebe
        celular.get("c1").lastPage = 15;
        celular.get("c1").lastOpenedAt = 200;
        celular.syncWithFolder(shared, "celular");
        notebook.syncWithFolder(shared, "notebook");
        assertEquals(15, notebook.get("n1").lastPage);

        assertTrue(new File(shared, "leitor-hq-notebook.json").isFile());
        assertTrue(new File(shared, "leitor-hq-celular.json").isFile());
    }

    @Test
    void sincronizacaoIgnoraArquivoQuebradoENaoLeOProprioArquivo() throws IOException {
        File shared = new File(tmp, "sync");
        shared.mkdirs();
        Files.write(new File(shared, "leitor-hq-outro.json").toPath(), "{ ainda copiando".getBytes("UTF-8"));
        Library lib = newLib();
        Comic c = comic("a", "A", "X");
        c.pageCount = 5;
        lib.putForTest(c);
        Library.ImportResult r = lib.syncWithFolder(shared, "meu id/estranho!");   // id é limpo para virar nome de arquivo
        assertEquals(0, r.updated);
        assertTrue(new File(shared, "leitor-hq-meuidestranho.json").isFile());
        lib.syncWithFolder(shared, "meu id/estranho!");   // segunda vez: ainda não lê o próprio arquivo
    }

    @Test
    void backupAutomaticoEUmPorDia() throws IOException {
        Library lib = newLib();
        lib.save();   // cria o arquivo
        lib.save();   // agora existe arquivo: faz o backup do dia
        lib.save();   // não faz de novo
        File[] backups = lib.backupDir().listFiles();
        assertNotNull(backups);
        assertEquals(1, backups.length);
    }

    @Test
    void exportaEImportaCasandoPorCaminhoEPorTitulo() throws IOException {
        // Aparelho A: leu o quadrinho até a página 8 e salvou a 3
        Library a = new Library(new File(tmp, "a/library.json"));
        Comic ca = comic("idA", "Batman 01", "Batman");
        ca.pageCount = 20;
        ca.lastPage = 8;
        ca.lastOpenedAt = 500;
        ca.favorite = true;
        ca.toggleBookmark(3);
        a.putForTest(ca);
        File backup = new File(tmp, "backup.json");
        a.exportTo(backup);

        // Aparelho B: mesmo quadrinho, outro caminho (id diferente), com outro marcador e progresso mais antigo
        Library b = new Library(new File(tmp, "b/library.json"));
        Comic cb = comic("idB", "Batman 01", "Batman");
        cb.pageCount = 20;
        cb.lastPage = 2;
        cb.lastOpenedAt = 100;
        cb.toggleBookmark(15);
        b.putForTest(cb);

        Library.ImportResult r = b.importFrom(backup);
        assertEquals(1, r.updated);
        Comic merged = b.get("idB");
        assertEquals(8, merged.lastPage);        // ficou o progresso mais recente
        assertTrue(merged.favorite);
        assertEquals(java.util.Arrays.asList(3, 15), merged.bookmarks);
    }

    @Test
    void importacaoIgnoraArquivoInvalido() throws IOException {
        File bad = new File(tmp, "ruim.json");
        Files.write(bad.toPath(), "isto não é json".getBytes("UTF-8"));
        assertThrows(IOException.class, () -> newLib().importFrom(bad));
    }

    @Test
    void marcarComoLidoEDesmarcar() {
        Comic c = comic("a", "A", "X");
        c.pageCount = 10;
        c.markRead(true);
        assertEquals(Comic.Status.READ, c.status());
        assertEquals(9, c.lastPage);
        c.markRead(false);
        assertEquals(Comic.Status.UNREAD, c.status());
        assertFalse(c.read);
        assertEquals(0, c.lastPage);
    }

    private static Comic comic(String id, String title, String collection) {
        Comic c = new Comic();
        c.id = id;
        c.title = title;
        c.collection = collection;
        c.path = "/inexistente/" + id;
        return c;
    }
}
