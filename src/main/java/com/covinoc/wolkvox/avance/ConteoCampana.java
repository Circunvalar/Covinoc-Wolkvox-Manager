package com.covinoc.wolkvox.avance;

import java.util.Map;

/**
 * Avance de una campaña preview, contado a partir de su exporte (campaign_15).
 *
 * @param asignada              true si se trató como base asignada
 * @param detectado             true si el modo se detectó solo (no lo eligió el usuario)
 * @param cargadosPorAgente     registros que traen cada agent_id (en una base asignada: sus registros)
 * @param gestionadosPorAgente  registros gestionados por cada agent_id
 */
public record ConteoCampana(String campaignId, String nombre, boolean asignada, boolean detectado,
                            int cargados, int gestionados, Map<String, Integer> cargadosPorAgente,
                            Map<String, Integer> gestionadosPorAgente) {

    public int pendientes() {
        return cargados - gestionados;
    }
}
