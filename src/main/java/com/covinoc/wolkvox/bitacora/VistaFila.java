package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.persistencia.FilaBitacora;

/** Una fila de la bitácora de la app para la pantalla. */
public record VistaFila(long id, long operacionId, long campanaId, String campaignId, String nombreCampana, String nombreLista,
                        String horaInicio, String horaFinal, int registrosCargados, Integer totalGestionado,
                        String estrategiaMarcacion, String descargaInforme, String troncal, int remarcaciones, String estadoCargue,
                        int bloquesConfirmados, int bloquesTotal, String mensaje, String observacion) {

    public static VistaFila de(FilaBitacora f, String observacion) {
        return new VistaFila(f.id, f.operacionId, f.campanaId, f.campaignId, f.nombreCampana, f.nombreLista, f.horaInicio,
                f.horaFinal, f.registrosCargados, f.totalGestionado, f.estrategiaMarcacion, f.descargaInforme, f.troncal,
                f.remarcaciones, f.estadoCargue.name(), f.bloquesConfirmados, f.bloquesTotal, f.mensaje,
                observacion == null ? "" : observacion);
    }
}
