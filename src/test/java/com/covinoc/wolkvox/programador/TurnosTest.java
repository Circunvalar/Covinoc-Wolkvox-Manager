package com.covinoc.wolkvox.programador;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static com.covinoc.wolkvox.programador.Turnos.siguienteTurno;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TurnosTest {

    private static LocalDateTime t(int h, int m, int s) {
        return LocalDateTime.of(2026, 10, 19, h, m, s);
    }

    @Test
    void reporteManualALas302NoMueveElSiguiente() {
        assertEquals(t(15, 15, 0), siguienteTurno(t(15, 2, 0), 15));
    }

    @Test
    void justoEnElTurnoPasaAlSiguiente() {
        assertEquals(t(15, 30, 0), siguienteTurno(t(15, 15, 0), 15));
    }

    @Test
    void unInstanteAntesDelTurnoCaeEnElTurno() {
        assertEquals(t(15, 0, 0), siguienteTurno(t(14, 59, 59).plusNanos(900_000_000), 15));
    }

    @Test
    void cruzaLaMedianoche() {
        assertEquals(LocalDateTime.of(2026, 10, 20, 0, 0), siguienteTurno(t(23, 50, 0), 15));
    }

    @Test
    void otrasPeriodicidades() {
        assertEquals(t(16, 0, 0), siguienteTurno(t(15, 2, 0), 60));
        assertEquals(t(15, 5, 0), siguienteTurno(t(15, 2, 0), 5));
        assertEquals(t(15, 30, 0), siguienteTurno(t(15, 2, 0), 30));
    }

    @Test
    void periodicidadValida() {
        assertNull(Turnos.errorPeriodicidad(15));
        assertNull(Turnos.errorPeriodicidad(60));
        assertTrue(Turnos.errorPeriodicidad(4).contains("mínima"));
        assertTrue(Turnos.errorPeriodicidad(7).contains("no divide"));
    }
}
