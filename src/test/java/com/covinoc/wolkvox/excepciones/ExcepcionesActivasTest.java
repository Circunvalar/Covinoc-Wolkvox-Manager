package com.covinoc.wolkvox.excepciones;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.excepciones.ExcepcionesActivas.Excepcion;
import com.covinoc.wolkvox.persistencia.ExcepcionDia.Tipo;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RF-ALE-20, RF-ALE-21 (CP-59): las excepciones del día sobre las alertas de tiempo. */
class ExcepcionesActivasTest {

    private static Infraccion pausa(String id, long segundos) {
        return new Infraccion(new Agente(id, "Agente " + id, "Pausa", segundos, null), TipoRegla.ESTADO, "Pausa",
                segundos, 600, null);
    }

    private static Infraccion acw(String id) {
        return new Infraccion(new Agente(id, "Agente " + id, "Ready", 10, null), TipoRegla.METRICA, "acw_time", 2400, 1800, null);
    }

    @Test
    void ampliarElLimiteSoloAlAgenteDeLaExcepcion() {
        ExcepcionesActivas e = new ExcepcionesActivas(List.of(new Excepcion("A", Tipo.AMPLIAR_LIMITE, "pausa", 7200L)));
        ExcepcionesActivas.Aplicadas r = e.aplicar(List.of(pausa("A", 3600), pausa("B", 660)));
        assertEquals(List.of("B"), r.alertas().stream().map(i -> i.agente().id()).toList());
        assertEquals(List.of("A"), r.exceptuadas().stream().map(i -> i.agente().id()).toList());
    }

    @Test
    void siPasaElNuevoLimiteSigueLaAlertaConEseLimite() {
        ExcepcionesActivas e = new ExcepcionesActivas(List.of(new Excepcion("A", Tipo.AMPLIAR_LIMITE, "Pausa", 1800L)));
        ExcepcionesActivas.Aplicadas r = e.aplicar(List.of(pausa("A", 3600)));
        assertEquals(1, r.alertas().size());
        assertEquals(1800, r.alertas().get(0).umbralSeg());
        assertTrue(r.exceptuadas().isEmpty());
    }

    @Test
    void excluirUnaReglaDejaLasDemas() {
        ExcepcionesActivas e = new ExcepcionesActivas(List.of(new Excepcion("A", Tipo.EXCLUIR_REGLA, "Pausa", null)));
        ExcepcionesActivas.Aplicadas r = e.aplicar(List.of(pausa("A", 3600), acw("A")));
        assertEquals(List.of("acw_time"), r.alertas().stream().map(Infraccion::regla).toList());
    }

    @Test
    void excluirTodasLasDeTiempoYDesconexionesSonIndependientes() {
        ExcepcionesActivas e = new ExcepcionesActivas(List.of(
                new Excepcion("A", Tipo.EXCLUIR_TIEMPOS, null, null),
                new Excepcion("B", Tipo.EXCLUIR_DESCONEXIONES, null, null)));
        ExcepcionesActivas.Aplicadas r = e.aplicar(List.of(pausa("A", 3600), acw("A"), pausa("B", 3600)));
        assertEquals(List.of("B"), r.alertas().stream().map(i -> i.agente().id()).toList());
        assertTrue(e.excluidoDeDesconexiones("B"));
        assertFalse(e.excluidoDeDesconexiones("A"));
    }

    @Test
    void sinMotivoNoSeGuarda() {
        ValidacionException ex = assertThrows(ValidacionException.class, () -> ServicioExcepciones.validar(
                new ServicioExcepciones.NuevaExcepcion("A", "Ana", Tipo.EXCLUIR_TIEMPOS, null, null, "  ")));
        assertTrue(ex.getMessage().contains("motivo"));
        assertThrows(ValidacionException.class, () -> ServicioExcepciones.validar(
                new ServicioExcepciones.NuevaExcepcion("A", "Ana", Tipo.AMPLIAR_LIMITE, "Pausa", null, "Autorizada")));
    }
}
