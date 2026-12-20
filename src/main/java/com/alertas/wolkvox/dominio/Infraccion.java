package com.alertas.wolkvox.dominio;

import java.util.List;
import java.util.Optional;

/**
 * Un agente que superó un umbral.
 *
 * @param regla      nombre del estado o de la métrica (ej. "Break", "acw_time")
 * @param asignacion cruce con la planta activa; null si el agente no está en la planta
 * @param skills     skills por las que se reporta la alerta (las seleccionadas que tiene el agente,
 *                   o todas las suyas si no hay filtro)
 */
public record Infraccion(Agente agente, TipoRegla tipo, String regla, long valorSeg, long umbralSeg,
                         Asignacion asignacion, List<String> skills) {

    public Infraccion {
        skills = skills == null ? List.of() : List.copyOf(skills);
    }

    public Infraccion(Agente agente, TipoRegla tipo, String regla, long valorSeg, long umbralSeg, Asignacion asignacion) {
        this(agente, tipo, regla, valorSeg, umbralSeg, asignacion, List.of());
    }

    public long excesoSeg() {
        return valorSeg - umbralSeg;
    }

    public Optional<Contacto> coordinador() {
        return Optional.ofNullable(asignacion).map(Asignacion::coordinador);
    }

    /** Skills unidas con coma, o "" si no tiene. */
    public String skillsTexto() {
        return String.join(", ", skills);
    }

    public Infraccion conAsignacion(Asignacion nueva) {
        return new Infraccion(agente, tipo, regla, valorSeg, umbralSeg, nueva, skills);
    }

    public Infraccion conSkills(List<String> nuevas) {
        return new Infraccion(agente, tipo, regla, valorSeg, umbralSeg, asignacion, nuevas);
    }
}
