package com.covinoc.wolkvox.dominio;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Una alerta ya reportada en un corte del día. El acumulado del día es la lista de todas.
 *
 * @param momento hora del corte en que salió
 * @param perfil  perfil de alertas activo en ese corte (puede ser null)
 * @param skills  skills por las que se reportó
 */
public record AlertaRegistrada(LocalDateTime momento, OrigenReporte origen, String perfil, List<String> skills,
                               String idAgente, String agente, String estado, TipoRegla tipo, String regla,
                               long valorSeg, long umbralSeg, String coordinador, String correoCoordinador) {

    public AlertaRegistrada {
        skills = skills == null ? List.of() : List.copyOf(skills);
    }

    public long excesoSeg() {
        return valorSeg - umbralSeg;
    }

    public String agenteVisible() {
        return agente == null || agente.isBlank() ? idAgente : agente;
    }
}
