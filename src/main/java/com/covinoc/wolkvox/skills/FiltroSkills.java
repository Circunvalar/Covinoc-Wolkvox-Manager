package com.covinoc.wolkvox.skills;

import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.util.Textos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Filtro principal de las alertas: solo se reportan los agentes que tienen alguna de las skills
 * seleccionadas. Cada alerta queda marcada con las skills por las que se reporta.
 */
public final class FiltroSkills {

    private FiltroSkills() {
    }

    /**
     * @param infracciones  alertas que se reportan
     * @param agentesSinSkills agentes descartados porque no se conoce ninguna skill suya
     * @param agentesOtrasSkills agentes descartados porque sus skills no están seleccionadas
     * @param filtroActivo  false si no hay skills seleccionadas (se reporta todo)
     */
    public record Resultado(List<Infraccion> infracciones, int agentesSinSkills, int agentesOtrasSkills,
                            boolean filtroActivo) {
    }

    public static Resultado aplicar(List<Infraccion> infracciones, SkillsAgentes skills) {
        List<String> seleccionadas = skills.seleccionadas();
        List<Infraccion> resultado = new ArrayList<>();
        Set<String> sinSkills = new HashSet<>();
        Set<String> otras = new HashSet<>();
        for (Infraccion i : infracciones) {
            List<String> delAgente = skills.de(i);
            if (seleccionadas.isEmpty()) {
                resultado.add(i.conSkills(delAgente));
                continue;
            }
            // Se usan los nombres tal como se seleccionaron, para que todo agrupe igual
            List<String> coinciden = seleccionadas.stream().filter(s -> Textos.contiene(delAgente, s)).toList();
            if (!coinciden.isEmpty()) {
                resultado.add(i.conSkills(coinciden));
            } else if (delAgente.isEmpty()) {
                sinSkills.add(i.agente().id());
            } else {
                otras.add(i.agente().id());
            }
        }
        return new Resultado(resultado, sinSkills.size(), otras.size(), !seleccionadas.isEmpty());
    }
}
