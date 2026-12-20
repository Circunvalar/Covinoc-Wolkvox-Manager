package com.covinoc.wolkvox.skills;

import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.util.Textos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Lo que se sabe de las skills de los agentes en un reporte. Une tres fuentes:
 * <ol>
 *   <li>la columna de skills de la planta activa,</li>
 *   <li>las skills encontradas en la API de Wolkvox (pestaña Skills),</li>
 *   <li>el campo de skills del JSON de tiempo real, si Wolkvox lo envía.</li>
 * </ol>
 *
 * @param porAgente      skills encontradas en Wolkvox, por ID de agente
 * @param seleccionadas  filtro de la operación; vacío = se reportan todas las alertas
 * @param campoTiempoReal campo del JSON de tiempo real con las skills
 */
public record SkillsAgentes(Map<String, List<String>> porAgente, List<String> seleccionadas,
                            String campoTiempoReal, List<String> camposNombre) {

    public SkillsAgentes {
        porAgente = Map.copyOf(porAgente);
        seleccionadas = List.copyOf(seleccionadas);
        camposNombre = List.copyOf(camposNombre);
    }

    public static SkillsAgentes vacio() {
        return new SkillsAgentes(Map.of(), List.of(), "skills", List.of("skill_name"));
    }

    /** Todas las skills conocidas del agente de la alerta, sin repetidos. */
    public List<String> de(Infraccion i) {
        List<String> todas = new ArrayList<>();
        if (i.asignacion() != null) {
            todas.addAll(i.asignacion().skills());
        }
        todas.addAll(porAgente.getOrDefault(i.agente().id().trim(), List.of()));
        if (campoTiempoReal != null && !campoTiempoReal.isBlank() && i.agente().datos() != null) {
            todas.addAll(ParserSkills.skillsDeCampo(i.agente().datos().get(campoTiempoReal), camposNombre));
        }
        return Textos.separarLista(String.join(",", todas));
    }
}
