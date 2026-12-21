package hq.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class SpreadsTest {
    @Test
    void umaPaginaPorTelaQuandoNaoEhDuasPaginas() {
        List<int[]> s = Spreads.build(3, new boolean[3], false, true);
        assertEquals(3, s.size());
        assertArrayEquals(new int[]{2}, s.get(2));
    }

    @Test
    void capaSozinhaEDepoisPares() {
        List<int[]> s = Spreads.build(5, new boolean[5], true, true);
        assertEquals(3, s.size());
        assertArrayEquals(new int[]{0}, s.get(0));
        assertArrayEquals(new int[]{1, 2}, s.get(1));
        assertArrayEquals(new int[]{3, 4}, s.get(2));
    }

    @Test
    void semCapaSozinhaOsParesComecamNaPrimeira() {
        List<int[]> s = Spreads.build(4, new boolean[4], true, false);
        assertEquals(2, s.size());
        assertArrayEquals(new int[]{0, 1}, s.get(0));
    }

    @Test
    void paginaLargaFicaSozinha() {
        boolean[] wide = {false, false, false, true, false, false};
        List<int[]> s = Spreads.build(6, wide, true, true);
        assertArrayEquals(new int[]{0}, s.get(0));
        assertArrayEquals(new int[]{1, 2}, s.get(1));
        assertArrayEquals(new int[]{3}, s.get(2));
        assertArrayEquals(new int[]{4, 5}, s.get(3));
    }

    @Test
    void paginaComVizinhaLargaFicaSozinha() {
        boolean[] wide = {false, false, true, false};
        List<int[]> s = Spreads.build(4, wide, true, true);
        assertArrayEquals(new int[]{1}, s.get(1));
        assertArrayEquals(new int[]{2}, s.get(2));
    }

    @Test
    void indiceDaTelaQueContemAPagina() {
        List<int[]> s = Spreads.build(5, new boolean[5], true, true);
        assertEquals(0, Spreads.indexOfPage(s, 0));
        assertEquals(1, Spreads.indexOfPage(s, 2));
        assertEquals(2, Spreads.indexOfPage(s, 4));
    }
}
