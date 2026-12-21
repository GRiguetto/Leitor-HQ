package hq.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PageCacheTest {
    @TempDir File tmp;

    @Test
    void descompactaUmaVezEReaproveitaDepois() throws IOException {
        File cbz = TestFiles.cbz(new File(tmp, "hq"), "a.cbz", "2.jpg", "1.jpg");
        File cache = new File(tmp, "cache");
        List<File> p1 = PageCache.prepare(cbz, "id1", cache, null);
        assertEquals(2, p1.size());
        // apaga o original: a segunda abertura precisa vir do cache
        assertTrue(cbz.delete());
        List<File> p2 = PageCache.prepare(cbz, "id1", cache, null);
        assertEquals(2, p2.size());
    }

    @Test
    void limpaOsMaisAntigosQuandoPassaDoLimiteEPreservaOAtual() throws IOException {
        File cache = new File(tmp, "cache");
        for (String id : new String[]{"velho", "meio", "novo"}) {
            File d = new File(cache, id);
            d.mkdirs();
            Files.write(new File(d, "00001.jpg").toPath(), new byte[1000]);
            new File(d, ".ok").createNewFile();
        }
        new File(cache, "velho").setLastModified(1_000_000L);
        new File(cache, "meio").setLastModified(2_000_000L);
        new File(cache, "novo").setLastModified(3_000_000L);

        PageCache.prune(cache, "novo", 2000); // cabem só 2 (cada um tem 1000 bytes)
        assertFalse(new File(cache, "velho").exists());
        assertTrue(new File(cache, "meio").exists());
        assertTrue(new File(cache, "novo").exists());

        PageCache.prune(cache, "novo", 1); // limite impossível: o atual continua
        assertTrue(new File(cache, "novo").exists());
        assertFalse(new File(cache, "meio").exists());
    }

    @Test
    void semLimiteNaoApagaNada() throws IOException {
        File cache = new File(tmp, "cache");
        File d = new File(cache, "a");
        d.mkdirs();
        Files.write(new File(d, "00001.jpg").toPath(), new byte[10]);
        new File(d, ".ok").createNewFile();
        PageCache.prune(cache, "outro", 0);
        assertTrue(d.exists());
    }
}
