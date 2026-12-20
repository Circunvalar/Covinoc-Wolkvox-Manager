package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.persistencia.ExporteCampana;

import java.time.LocalDateTime;

/** Un exporte registrado, para la página. */
public record VistaExporte(String campaignId, String nombreCampana, String archivo, String usuario, LocalDateTime fechaHora,
                           Integer registros, Integer totalWolkvox, String resultado, String mensaje) {

    public static VistaExporte de(ExporteCampana e) {
        return new VistaExporte(e.campaignId, e.nombreCampana, e.archivo, e.usuario, e.fechaHora, e.registros,
                e.totalWolkvox, e.resultado.name(), e.mensaje);
    }
}
