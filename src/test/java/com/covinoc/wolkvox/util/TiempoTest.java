package com.covinoc.wolkvox.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TiempoTest {

    @Test
    void interpretaFormatosDeLaApi() {
        assertEquals(1361, Tiempo.segundosDesdeApi("00:22:41"));
        assertEquals(90, Tiempo.segundosDesdeApi("1:30"));
        assertEquals(90000, Tiempo.segundosDesdeApi("25:00:00"));
        assertEquals(125, Tiempo.segundosDesdeApi("125"));
        assertEquals(-1, Tiempo.segundosDesdeApi("abc"));
        assertEquals(-1, Tiempo.segundosDesdeApi(""));
        assertEquals(-1, Tiempo.segundosDesdeApi((String) null));
    }

    @Test
    void entradaDelUsuarioAceptaHorasOMinutos() {
        assertEquals(900, Tiempo.segundosDesdeEntrada("00:15:00"));
        assertEquals(900, Tiempo.segundosDesdeEntrada("15"));
        assertEquals(3725, Tiempo.segundosDesdeEntrada(" 1:02:05 "));
        assertEquals(30, Tiempo.segundosDesdeEntrada("0,5"));
        assertEquals(90, Tiempo.segundosDesdeEntrada("1.5"));
    }

    @Test
    void entradaInvalidaExplicaElFormato() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Tiempo.segundosDesdeEntrada("15:00"));
        assertEquals("'15:00' no es un tiempo válido. Escribe minutos (ej. 15 o 0,5) o HH:MM:SS (ej. 00:15:00)", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> Tiempo.segundosDesdeEntrada("00:75:00"));
    }

    @Test
    void formatea() {
        assertEquals("00:07:41", Tiempo.formato(461));
        assertEquals("26:00:00", Tiempo.formato(93600));
        assertEquals("", Tiempo.formato(-1));
    }
}
