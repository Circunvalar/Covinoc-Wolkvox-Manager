package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.avance.ServicioAvance;
import com.covinoc.wolkvox.exportes.ServicioExportes;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Avance de campañas preview: configuración, Excel (solo en el equipo de quien lo descarga) y envío a Teams. */
@Path("/api/operaciones/{id}/avance")
@Consumes(MediaType.APPLICATION_JSON)
public class AvanceRecurso {

    /** Campañas elegidas; vacío = las marcadas para el avance general. */
    public record Seleccion(List<Long> campanas) {
        List<Long> ids() {
            return campanas == null ? List.of() : campanas;
        }
    }

    @Inject
    ServicioAvance avance;

    @Inject
    ObjectMapper json;

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public ServicioAvance.Config config(@PathParam("id") long id) {
        return avance.config(id);
    }

    @PUT
    @Produces(MediaType.APPLICATION_JSON)
    public ServicioAvance.Config guardar(@PathParam("id") long id, ServicioAvance.CambioConfig cambio) {
        return avance.guardar(id, cambio);
    }

    @POST
    @Path("/excel")
    public Response excel(@PathParam("id") long id, Seleccion seleccion) throws InterruptedException, IOException {
        ServicioAvance.ArchivoAvance a = avance.excel(id, seleccion == null ? List.of() : seleccion.ids());
        StreamingOutput cuerpo = salida -> ServicioExportes.enviarYBorrar(a.archivo(), salida);
        String ascii = a.nombre().replaceAll("[^A-Za-z0-9._ -]", "_");
        String nombre = URLEncoder.encode(a.nombre(), StandardCharsets.UTF_8).replace("+", "%20");
        return Response.ok(cuerpo, ExportesRecurso.XLSX)
                .header("Content-Disposition", "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + nombre)
                .header("X-Exporte-Archivo", nombre)
                .header("X-Avance-Avisos", URLEncoder.encode(json.writeValueAsString(a.avisos()), StandardCharsets.UTF_8).replace("+", "%20"))
                .header("Cache-Control", "no-store")
                .build();
    }

    @POST
    @Path("/teams")
    @Produces(MediaType.APPLICATION_JSON)
    public ServicioAvance.Envio teams(@PathParam("id") long id, Seleccion seleccion) throws InterruptedException {
        return avance.enviarTeams(id, seleccion == null ? List.of() : seleccion.ids(), false);
    }
}
