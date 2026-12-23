package com.covinoc.wolkvox.avance;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProgramadorAvanceTest {

    private static final LocalDateTime DIA = LocalDateTime.of(2026, 12, 23, 0, 0);

    @Test
    void turnosFijosDelRelojDentroDelHorario() {
        assertEquals(DIA.withHour(8).withMinute(30), ProgramadorAvance.siguiente(DIA.withHour(8).withMinute(5), 30, "07:00", "19:00"));
        // Fuera del horario: espera al inicio
        assertEquals(DIA.withHour(7), ProgramadorAvance.siguiente(DIA.withHour(2), 30, "07:00", "19:00"));
        // Después del fin: al día siguiente
        assertEquals(DIA.plusDays(1).withHour(7), ProgramadorAvance.siguiente(DIA.withHour(19).withMinute(10), 60, "07:00", "19:00"));
        assertEquals(DIA.withHour(19), ProgramadorAvance.siguiente(DIA.withHour(18).withMinute(30), 30, "07:00", "19:00"),
                "el fin es inclusive");
    }

    @Test
    void horario() {
        assertTrue(ServicioAvance.enHorario(LocalTime.of(7, 0), "07:00", "19:00"));
        assertFalse(ServicioAvance.enHorario(LocalTime.of(6, 59), "07:00", "19:00"));
        assertFalse(ServicioAvance.enHorario(LocalTime.of(19, 1), "07:00", "19:00"));
    }
}
