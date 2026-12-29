package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tablas de la bitácora (V11). Datos inventados. */
@QuarkusTest
class PersistenciaBitacoraTest {

    @Test
    void guardaYLeeUnaFilaDelDia() {
        LocalDate dia = LocalDate.of(2026, 12, 29);
        QuarkusTransaction.requiringNew().run(() -> {
            FilaBitacora f = new FilaBitacora();
            f.fecha = dia;
            f.operacionId = 900L;
            f.campanaId = 901L;
            f.campaignId = "7001";
            f.nombreCampana = "CAMPANA PRUEBA";
            f.nombreLista = "LISTA_PRUEBA";
            f.horaInicio = "10:00";
            f.horaFinal = "17:00";
            f.estrategiaMarcacion = "PREDICTIVA";
            f.estadoCargue = FilaBitacora.Estado.EN_COLA;
            f.creadaEn = LocalDateTime.of(2026, 12, 29, 9, 0);
            f.persist();
        });
        QuarkusTransaction.requiringNew().run(() -> {
            FilaBitacora f = FilaBitacora.buscar(dia, 901L).orElseThrow();
            assertEquals("LISTA_PRUEBA", f.nombreLista);
            assertEquals(0, f.remarcaciones);
            assertEquals(1, FilaBitacora.delDia(dia, 900L).size());
            assertTrue(FilaBitacora.delDia(dia.plusDays(1)).isEmpty());
        });
    }

    @Test
    void activaSoloElDiaQueSeMarco() {
        Campana c = new Campana();
        c.activaDia = LocalDate.of(2026, 12, 28);
        assertFalse(c.activaEn(LocalDate.of(2026, 12, 29)), "lo de ayer no cuenta hoy");
        assertTrue(c.activaEn(LocalDate.of(2026, 12, 28)));
        assertEquals("PREDICTIVA", c.tipoMarcacion);
    }

    @Test
    void ajustesPorDefecto() {
        int pausa = QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().pausaSegundos);
        assertEquals(30, pausa);
    }
}
