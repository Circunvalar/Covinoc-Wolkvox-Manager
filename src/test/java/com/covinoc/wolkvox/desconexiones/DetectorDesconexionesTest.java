package com.covinoc.wolkvox.desconexiones;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** RF-ALE-24, RF-ALE-25: planta del día por Login - Logout y desconectados por tiempo real. */
class DetectorDesconexionesTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 21, 13, 0);

    private static SesionDia sesion(String id, LocalDateTime logout) {
        return new SesionDia(id, "Agente " + id, "doc" + id, AHORA.withHour(7), logout);
    }

    @Test
    void quienNoEstaEnElTiempoRealEstaDesconectadoDesdeSuLogout() {
        List<DetectorDesconexiones.Desconectado> r = DetectorDesconexiones.detectar(List.of(
                sesion("1", AHORA.minusMinutes(2)),     // conectado (logout ≈ hora de la consulta)
                sesion("2", AHORA.minusMinutes(59)),
                sesion("3", AHORA.minusMinutes(20))), Set.of("1"), AHORA);
        assertEquals(List.of("2", "3"), r.stream().map(d -> d.sesion().agenteId()).toList());
        assertEquals(List.of(59L, 20L), r.stream().map(DetectorDesconexiones.Desconectado::minutos).toList());
    }

    @Test
    void leeLaRespuestaDeWolkvox() throws Exception {
        ClienteSesionesWolkvox cliente = new ClienteSesionesWolkvox();
        cliente.json = new ObjectMapper();
        List<SesionDia> s = cliente.parsear("""
                {"code":"200","error":null,"msg":"2 records were found","data":[
                  {"agent_name":"PERSONA UNO","agent_id":"501","agent_dni":"111","date":"2026-12-21",
                   "login":"2026-12-21 06:58:04","logout":"2026-12-21 13:00:37","login_time":"06:01:20"},
                  {"agent_name":"PERSONA DOS","agent_id":"502","agent_dni":"222","date":"2026-12-21",
                   "login":"2026-12-21 07:01:42","logout":"","login_time":"04:59:43"}]}""");
        assertEquals(1, s.size());
        assertEquals("501", s.get(0).agenteId());
        assertEquals(LocalDateTime.of(2026, 12, 21, 13, 0, 37), s.get(0).logout());
    }
}
