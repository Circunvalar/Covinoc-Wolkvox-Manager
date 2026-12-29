package com.covinoc.wolkvox.campanas;

import com.covinoc.wolkvox.exportes.VistaExporte;

import java.time.LocalDateTime;

/**
 * Campaña registrada, para la página.
 *
 * @param tipo        "preview" o "predictive"
 * @param exporteHoy  último exporte del día, o null si aún no se ha exportado hoy
 */
public record VistaCampana(long id, String campaignId, String nombre, String tipo, String tipoWolkvox, String skillId,
                           String agregadaPor, LocalDateTime agregadaEn, VistaExporte exporteHoy, String tipoMarcacion,
                           boolean activaHoy) {
}
