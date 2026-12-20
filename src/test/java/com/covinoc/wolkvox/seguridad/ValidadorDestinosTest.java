package com.covinoc.wolkvox.seguridad;

import com.covinoc.wolkvox.config.ConfigPrueba;
import com.covinoc.wolkvox.error.ValidacionException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ValidadorDestinosTest {

    private static ValidadorDestinos validador(boolean locales) {
        ValidadorDestinos v = new ValidadorDestinos();
        v.config = ConfigPrueba.crear(Map.of(
                "permitirServiciosLocales", locales,
                "teams.dominiosPermitidos", List.of("logic.azure.com", "powerplatform.com")));
        return v;
    }

    @Test
    void servidorSoloPuedeSerUnCodigo() {
        ValidadorDestinos v = validador(false);
        assertEquals("https://wv0042.wolkvox.com/api/v2/real_time.php?api=agents", v.urlWolkvox(" 0042 ").toString());
        for (String malo : List.of("evil.com/x", "0042.attacker.net#", "", "a b", "127.0.0.1")) {
            assertThrows(ValidacionException.class, () -> v.validarServidor(malo), malo);
        }
    }

    @Test
    void webhookDebeSerHttpsDeTeams() {
        ValidadorDestinos v = validador(false);
        v.validarWebhook("https://prod-12.westus.logic.azure.com:443/workflows/abc/triggers/manual/paths/invoke?sig=x");
        v.validarWebhook("https://x.environment.api.powerplatform.com/powerautomate/automations/direct/1");
        for (String malo : List.of("http://prod-12.westus.logic.azure.com/x", "https://logic.azure.com.evil.com/x",
                "https://169.254.169.254/latest/meta-data", "https://localhost:8080/x", "nada")) {
            assertThrows(ValidacionException.class, () -> v.validarWebhook(malo), malo);
        }
    }

    @Test
    void urlDeSkillsCodificaElValorYExigeHttps() {
        ValidadorDestinos v = validador(false);
        assertEquals("https://wv0042.wolkvox.com/api/v2/skills.php?skill=Ventas%20%26%20M%C3%A1s%2Fx",
                v.urlSkills("https://wv{servidor}.wolkvox.com/api/v2/skills.php?skill={skill}", "0042", "{skill}",
                        "Ventas & Más/x").toString());
        assertThrows(ValidacionException.class,
                () -> v.urlSkills("http://wv{servidor}.wolkvox.com/x?a={agente}", "0042", "{agente}", "1"));
    }

    @Test
    void localhostSoloSiSePermiteParaPruebas() {
        validador(true).validarWebhook("http://localhost:9999/teams");
        assertThrows(ValidacionException.class, () -> validador(false).validarWebhook("http://localhost:9999/teams"));
    }
}
