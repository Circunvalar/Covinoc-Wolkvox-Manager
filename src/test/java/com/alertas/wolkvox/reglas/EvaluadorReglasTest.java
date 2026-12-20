package com.alertas.wolkvox.reglas;

import com.alertas.wolkvox.dominio.Agente;
import com.alertas.wolkvox.dominio.Infraccion;
import com.alertas.wolkvox.dominio.TipoRegla;
import com.alertas.wolkvox.fuente.ParserRespuestaWolkvox;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EvaluadorReglasTest {

    @Test
    void detectaEstadosSinImportarTildesYMetricasOrdenadasPorExceso() throws Exception {
        List<Agente> agentes = new ParserRespuestaWolkvox("time_state_now").parsear("""
                [{"agent_id":"1","agent_name":"Ana","agent_status":"BAÑO","time_state_now":"00:07:00","acw_time":"00:10:00"},
                 {"agent_id":"2","agent_name":"Luis","agent_status":"Ready","time_state_now":"02:00:00","acw_time":"00:45:00"},
                 {"agent_id":"3","agent_name":"Eva","agent_status":"Almuerzo","time_state_now":"00:45:00"}]""");
        ReglasTiempo reglas = new ReglasTiempo(Map.of("Bano", 300L, "Almuerzo", 3600L), Map.of("acw_time", 1800L), List.of());

        List<Infraccion> r = new EvaluadorReglas().evaluar(agentes, reglas);

        assertEquals(2, r.size());
        assertEquals("2", r.get(0).agente().id());
        assertEquals(TipoRegla.METRICA, r.get(0).tipo());
        assertEquals(900, r.get(0).excesoSeg());
        assertEquals("1", r.get(1).agente().id());
        assertEquals(TipoRegla.ESTADO, r.get(1).tipo());
        assertEquals(120, r.get(1).excesoSeg());
    }
}
