package com.covinoc.wolkvox.skills;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FiltroSkillsTest {

    private static Infraccion alerta(String id, List<String> skillsPlanta, String skillsTiempoReal) {
        ObjectNode datos = JsonNodeFactory.instance.objectNode();
        if (skillsTiempoReal != null) {
            datos.put("skills", skillsTiempoReal);
        }
        Agente a = new Agente(id, "Agente " + id, "Break", 1000, datos);
        Asignacion asig = skillsPlanta == null ? null : new Asignacion(id, "", new Contacto("Laura", ""), skillsPlanta);
        return new Infraccion(a, TipoRegla.ESTADO, "Break", 1000, 900, asig);
    }

    @Test
    void soloQuedanLosAgentesDeLasSkillsSeleccionadasConElNombreElegido() {
        SkillsAgentes skills = new SkillsAgentes(Map.of("3", List.of("Soporte")), List.of("Ventas", "Soporte"),
                "skills", List.of("skill_name"));
        FiltroSkills.Resultado r = FiltroSkills.aplicar(List.of(
                alerta("1", List.of("VENTAS", "Retención"), null),
                alerta("2", List.of("Retención"), null),
                alerta("3", null, null),
                alerta("4", null, "ventas; cobranza"),
                alerta("5", null, null)), skills);

        assertTrue(r.filtroActivo());
        assertEquals(List.of("1", "3", "4"), r.infracciones().stream().map(i -> i.agente().id()).toList());
        assertEquals(List.of("Ventas"), r.infracciones().get(0).skills(), "se usa la forma seleccionada");
        assertEquals(List.of("Soporte"), r.infracciones().get(1).skills(), "skill encontrada en Wolkvox");
        assertEquals(List.of("Ventas"), r.infracciones().get(2).skills(), "skill del tiempo real");
        assertEquals(1, r.agentesOtrasSkills());
        assertEquals(1, r.agentesSinSkills());
    }

    @Test
    void sinSeleccionSeReportaTodoConSusSkills() {
        FiltroSkills.Resultado r = FiltroSkills.aplicar(List.of(alerta("1", List.of("Ventas"), "Soporte"),
                alerta("2", null, null)), SkillsAgentes.vacio());
        assertFalse(r.filtroActivo());
        assertEquals(2, r.infracciones().size());
        assertEquals(List.of("Ventas", "Soporte"), r.infracciones().get(0).skills());
        assertEquals(List.of(), r.infracciones().get(1).skills());
    }
}
