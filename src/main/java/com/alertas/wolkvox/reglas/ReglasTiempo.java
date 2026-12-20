package com.alertas.wolkvox.reglas;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reglas de tiempo vigentes de una operación.
 *
 * @param estados      nombre del estado -> segundos máximos en ese estado
 * @param metricas     campo de Wolkvox -> segundos máximos acumulados
 * @param advertencias filas del Excel que se ignoraron y por qué
 */
public record ReglasTiempo(Map<String, Long> estados, Map<String, Long> metricas, List<String> advertencias) {

    public ReglasTiempo {
        estados = Collections.unmodifiableMap(new LinkedHashMap<>(estados));
        metricas = Collections.unmodifiableMap(new LinkedHashMap<>(metricas));
        advertencias = List.copyOf(advertencias);
    }

    public boolean vacias() {
        return estados.isEmpty() && metricas.isEmpty();
    }
}
