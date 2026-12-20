package com.alertas.wolkvox.tarjeta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotorPlantillasTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private final MotorPlantillas motor = new MotorPlantillas();

    private MotorPlantillas.Resultado render(String plantilla, Map<String, Object> datos) throws Exception {
        return motor.renderizar(mapper.readTree(plantilla), datos);
    }

    @Test
    void sustituyeVariablesYRepiteConData() throws Exception {
        Map<String, Object> datos = Map.of(
                "operacion", "Ventas",
                "grupos", List.of(
                        Map.of("coordinador", "<at>Laura</at>", "alertas", List.of(Map.of("agente", "Ana"), Map.of("agente", "Luis"))),
                        Map.of("coordinador", "Jorge", "alertas", List.of(Map.of("agente", "María")))));

        JsonNode r = render("""
                {"type":"AdaptiveCard","body":[
                  {"type":"TextBlock","text":"Operación ${operacion}"},
                  {"type":"Container","$data":"${grupos}","items":[
                     {"type":"TextBlock","text":"${coordinador} (${$index}) de ${$root.operacion}"},
                     {"type":"TextBlock","$data":"${alertas}","text":"- ${agente} [${operacion}]"}]}]}""", datos).tarjeta();

        JsonNode cuerpo = r.get("body");
        assertEquals("Operación Ventas", cuerpo.get(0).get("text").asText());
        assertEquals(3, cuerpo.size(), "un contenedor por grupo");
        assertEquals("<at>Laura</at> (0) de Ventas", cuerpo.get(1).get("items").get(0).get("text").asText());
        assertEquals("- Luis [Ventas]", cuerpo.get(1).get("items").get(2).get("text").asText(), "busca hacia afuera");
        assertEquals("Jorge (1) de Ventas", cuerpo.get(2).get("items").get(0).get("text").asText());
        assertTrue(r.toString().indexOf("$data") < 0, "las directivas no se envían a Teams");
    }

    @Test
    void whenOcultaElementosYTiposSeConservan() throws Exception {
        JsonNode r = render("""
                {"type":"AdaptiveCard","body":[
                  {"type":"TextBlock","text":"hay más","$when":"${hay_mas}"},
                  {"type":"TextBlock","text":"todo cabe","$when":"${!hay_mas}"},
                  {"type":"TextBlock","text":"x","isVisible":"${hay_mas}","maxLines":"${n}"}]}""",
                Map.of("hay_mas", false, "n", 3)).tarjeta();

        assertEquals(2, r.get("body").size());
        assertEquals("todo cabe", r.get("body").get(0).get("text").asText());
        assertTrue(r.get("body").get(1).get("isVisible").isBoolean());
        assertEquals(3, r.get("body").get(1).get("maxLines").asInt());
    }

    @Test
    void variableInexistenteQuedaVaciaConAviso() throws Exception {
        MotorPlantillas.Resultado r = render("""
                {"type":"AdaptiveCard","body":[{"type":"TextBlock","text":"Hola ${nadie}!"}]}""", Map.of());
        assertEquals("Hola !", r.tarjeta().get("body").get(0).get("text").asText());
        assertEquals(List.of("La variable ${nadie} no existe; se dejó vacía."), r.advertencias());
    }
}
