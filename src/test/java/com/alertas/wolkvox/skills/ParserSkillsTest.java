package com.alertas.wolkvox.skills;

import com.alertas.wolkvox.error.FuenteDatosException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ParserSkillsTest {

    private final ParserSkills parser = new ParserSkills(List.of("skill_name", "skill"), List.of("agent_id", "id"));

    @Test
    void leeSkillsEnObjetosTextosYCampoSkills() throws Exception {
        assertEquals(List.of("Soporte", "Ventas"),
                parser.skills("{\"code\":200,\"data\":[{\"skill_name\":\"Soporte\"},{\"skill\":\"Ventas\"},{\"skill_name\":\"soporte\"}]}"));
        assertEquals(List.of("A", "B"), parser.skills("[\"A\", \"B\"]"));
        assertEquals(List.of("X", "Y"), parser.skills("{\"data\":{\"agent_id\":\"1\",\"skills\":\"X, Y\"}}"));
    }

    @Test
    void leeAgentesDeUnaSkill() throws Exception {
        assertEquals(List.of("1001", "1002"),
                parser.agentes("{\"code\":200,\"data\":[{\"agent_id\":\"1001\"},{\"id\":1002},{\"agent_id\":\"1001\"}]}"));
    }

    @Test
    void codigoDeErrorDeWolkvoxEsExcepcion() {
        assertThrows(FuenteDatosException.class, () -> parser.skills("{\"code\":401,\"msg\":\"token\"}"));
    }

    @Test
    void skillsDeCampoDeTiempoReal() throws Exception {
        var mapper = new ObjectMapper();
        assertEquals(List.of("A", "B"), ParserSkills.skillsDeCampo(mapper.readTree("\"A;B\""), List.of("skill_name")));
        assertEquals(List.of("A", "C"), ParserSkills.skillsDeCampo(
                mapper.readTree("[{\"skill_name\":\"A\"},\"C\"]"), List.of("skill_name")));
    }
}
