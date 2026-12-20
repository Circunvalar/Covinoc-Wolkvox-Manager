package com.alertas.wolkvox.api;

import jakarta.ws.rs.core.Response;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;

/** Respuestas de descarga de archivos Excel. */
final class Descargas {

    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private Descargas() {
    }

    static Response excel(String nombre, byte[] contenido) {
        String seguro = nombre == null ? "archivo.xlsx" : nombre.replaceAll("[^A-Za-z0-9._-]", "_");
        return Response.ok(contenido, XLSX)
                .header("Content-Disposition", "attachment; filename=\"" + seguro + "\"; filename*=UTF-8''"
                        + URLEncoder.encode(seguro, StandardCharsets.UTF_8))
                .header("Cache-Control", "no-store")
                .build();
    }
}
