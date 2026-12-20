package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.exportes.ServicioExportes;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Exportes de campañas. Son POST porque cada exporte queda registrado; la respuesta es el archivo,
 * y las cifras van en cabeceras para que la página avise si el exporte puede estar incompleto.
 */
@Path("/api/operaciones/{id}")
public class ExportesRecurso {

    static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    @Inject
    ServicioExportes exportes;

    @Inject
    ObjectMapper json;

    @POST
    @Path("/campanas/{campanaId}/exporte")
    public Response exportar(@PathParam("id") long id, @PathParam("campanaId") long campanaId)
            throws FuenteDatosException, InterruptedException, IOException {
        ServicioExportes.ArchivoExporte a = exportes.exportar(id, campanaId);
        return archivo(a.archivo(), a.nombre(), XLSX)
                .header("X-Exporte-Registros", a.resumen().registros())
                .header("X-Exporte-Total", a.resumen().totalWolkvox() == null ? "" : a.resumen().totalWolkvox())
                .header("X-Exporte-Incompleto", a.resumen().posiblementeIncompleto())
                .build();
    }

    @POST
    @Path("/exportes/todas")
    public Response exportarTodas(@PathParam("id") long id) throws FuenteDatosException, InterruptedException, IOException {
        ServicioExportes.ArchivoTodas a = exportes.exportarTodas(id);
        return archivo(a.archivo(), a.nombre(), "application/zip")
                .header("X-Exporte-Resumen", URLEncoder.encode(json.writeValueAsString(a.resultados()), StandardCharsets.UTF_8).replace("+", "%20"))
                .build();
    }

    private static Response.ResponseBuilder archivo(java.nio.file.Path temporal, String nombre, String tipo) {
        StreamingOutput cuerpo = salida -> ServicioExportes.enviarYBorrar(temporal, salida);
        String ascii = nombre.replaceAll("[^A-Za-z0-9._ -]", "_");
        return Response.ok(cuerpo, tipo)
                .header("Content-Disposition", "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''"
                        + URLEncoder.encode(nombre, StandardCharsets.UTF_8).replace("+", "%20"))
                .header("X-Exporte-Archivo", URLEncoder.encode(nombre, StandardCharsets.UTF_8).replace("+", "%20"))
                .header("Cache-Control", "no-store");
    }
}
