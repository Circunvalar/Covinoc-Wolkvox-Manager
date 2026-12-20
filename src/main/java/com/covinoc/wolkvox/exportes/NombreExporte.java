package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.campanas.TipoCampana;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Nombre del archivo de exporte: {@code <ID campaña>-<tipo>-<nombre campaña>-<ddMMaaaa>.xlsx}.
 * Es el nombre que da Wolkvox a su exporte, sin la hora y con el ID de la campaña al inicio.
 */
public final class NombreExporte {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("ddMMyyyy");

    private NombreExporte() {
    }

    public static String generar(String campaignId, TipoCampana tipo, String nombreCampana, LocalDate fecha) {
        return limpiar(campaignId) + "-" + tipo.textoArchivo() + "-" + limpiar(nombreCampana) + "-" + FECHA.format(fecha) + ".xlsx";
    }

    /** Reemplaza los caracteres que Windows no permite en nombres de archivo (RF-EXP-07). */
    static String limpiar(String texto) {
        String t = texto == null ? "" : texto.strip();
        if (t.isEmpty()) {
            return "sin nombre";
        }
        return t.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
    }
}
