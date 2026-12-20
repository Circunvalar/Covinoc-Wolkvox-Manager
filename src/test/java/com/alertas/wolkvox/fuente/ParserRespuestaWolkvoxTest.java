package com.alertas.wolkvox.fuente;

import com.alertas.wolkvox.dominio.Agente;
import com.alertas.wolkvox.error.FuenteDatosException;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParserRespuestaWolkvoxTest {

    private final ParserRespuestaWolkvox parser = new ParserRespuestaWolkvox("time_state_now");

    @Test
    void leeLaListaDentroDeData() throws Exception {
        List<Agente> agentes = parser.parsear("""
                {"code":200,"error":null,"msg":"Ok","data":[
                  {"agent_id":"1001","agent_name":"Ana","agent_status":"Break","time_state_now":"00:22:41"},
                  {"agent_id":1002,"agent_name":"Luis","agent_status":"Ready","time_state_now":35},
                  {"agent_name":"sin id"}
                ]}""");
        assertEquals(2, agentes.size());
        assertEquals("1001", agentes.get(0).id());
        assertEquals(1361, agentes.get(0).segundosEnEstado());
        assertEquals("1002", agentes.get(1).id());
        assertEquals(35, agentes.get(1).segundosEnEstado());
    }

    @Test
    void aceptaArregloEnLaRaizYDataVacia() throws Exception {
        assertEquals(1, parser.parsear("[{\"agent_id\":\"1\"}]").size());
        assertEquals(0, parser.parsear("{\"code\":200,\"data\":[]}").size());
        assertEquals(0, parser.parsear("{\"code\":200,\"data\":null}").size());
    }

    @Test
    void codeDistintoDe200EsError() {
        FuenteDatosException e = assertThrows(FuenteDatosException.class,
                () -> parser.parsear("{\"code\":401,\"error\":\"Token invalido\",\"data\":null}"));
        assertEquals("Wolkvox devolvió code=401: Token invalido. Revisa el token de Wolkvox de la operación", e.getMessage());
    }

    @Test
    void respuestaNoJsonEsError() {
        FuenteDatosException e = assertThrows(FuenteDatosException.class,
                () -> parser.parsear("<html>Mantenimiento</html>"));
        assertTrue(e.getMessage().contains("no es un JSON válido"));
    }
}
