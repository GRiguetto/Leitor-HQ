package hq.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class NaturalOrderTest {
    @Test
    void numerosVemEmOrdemNumericaENaoDeTexto() {
        List<String> l = new ArrayList<>(Arrays.asList("p10.jpg", "p2.jpg", "p1.jpg", "p20.jpg", "p3.jpg"));
        l.sort(NaturalOrder.INSTANCE);
        assertEquals(Arrays.asList("p1.jpg", "p2.jpg", "p3.jpg", "p10.jpg", "p20.jpg"), l);
    }

    @Test
    void ignoraMaiusculasEZerosAEsquerda() {
        List<String> l = new ArrayList<>(Arrays.asList("B02", "a10", "A2", "b01"));
        l.sort(NaturalOrder.INSTANCE);
        assertEquals(Arrays.asList("A2", "a10", "b01", "B02"), l);
    }

    @Test
    void pastasContamNoCaminhoCompleto() {
        List<String> l = new ArrayList<>(Arrays.asList("cap10/01.jpg", "cap2/01.jpg", "cap2/02.jpg"));
        l.sort(NaturalOrder.INSTANCE);
        assertEquals(Arrays.asList("cap2/01.jpg", "cap2/02.jpg", "cap10/01.jpg"), l);
    }
}
