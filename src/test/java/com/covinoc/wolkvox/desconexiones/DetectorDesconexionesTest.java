package com.covinoc.wolkvox.desconexiones;

import com.covinoc.wolkvox.dominio.Agente;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DetectorDesconexionesTest {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 22, 8, 0);

    private static Agente agente(String id) {
        return new Agente(id, "Agente " + id, "Ready", 10, null);
    }

    private static Map<String, DetectorDesconexiones.Visto> comoMapa(List<DetectorDesconexiones.Visto> vistos) {
        Map<String, DetectorDesconexiones.Visto> m = new HashMap<>();
        vistos.forEach(v -> m.put(v.agenteId(), v));
        return m;
    }

    @Test
    void cuentaReportesSeguidosSinAparecerYSeReiniciaAlVolver() {
        var r1 = DetectorDesconexiones.registrar(Map.of(), List.of(agente("1"), agente("2")), T0);
        assertTrue(r1.desconectados().isEmpty(), "el primer reporte solo registra");

        // Pasen 5 o 50 minutos, cuenta el reporte
        var r2 = DetectorDesconexiones.registrar(comoMapa(r1.vistos()), List.of(agente("1")), T0.plusMinutes(5));
        assertEquals(1, r2.desconectados().size());
        assertEquals("2", r2.desconectados().get(0).agenteId());
        assertEquals(1, r2.desconectados().get(0).ausencias());
        assertEquals(T0, r2.desconectados().get(0).ultimaVez(), "desconectado desde el último reporte en que apareció");

        var r3 = DetectorDesconexiones.registrar(comoMapa(r2.vistos()), List.of(agente("1")), T0.plusMinutes(55));
        var r4 = DetectorDesconexiones.registrar(comoMapa(r3.vistos()), List.of(agente("1")), T0.plusMinutes(60));
        assertEquals(3, r4.desconectados().get(0).ausencias());

        var r5 = DetectorDesconexiones.registrar(comoMapa(r4.vistos()), List.of(agente("1"), agente("2")), T0.plusMinutes(70));
        assertTrue(r5.desconectados().isEmpty(), "volvió: ausencias en cero");
        var r6 = DetectorDesconexiones.registrar(comoMapa(r5.vistos()), List.of(agente("1")), T0.plusMinutes(80));
        assertEquals(1, r6.desconectados().get(0).ausencias(), "caso nuevo");
        assertEquals(T0.plusMinutes(70), r6.desconectados().get(0).ultimaVez());
        assertEquals(T0, comoMapa(r6.vistos()).get("2").primeraVez());
    }

    @Test
    void quienNoSeHaVistoHoyNoEstaDesconectado() {
        var r = DetectorDesconexiones.registrar(Map.of(), List.of(agente("1")), T0);
        var r2 = DetectorDesconexiones.registrar(comoMapa(r.vistos()), List.of(agente("1"), agente("9")), T0.plusMinutes(15));
        assertTrue(r2.desconectados().isEmpty());
        assertEquals(2, r2.vistos().size());
    }
}
