package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.avance.PlantillaAvance;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

    // ---------------- Editor del mensaje de Teams ----------------

    /** Lo que el editor necesita: diseño de fábrica, columnas de cada tabla y variables. */
    public record Ayuda(PlantillaAvance porDefecto, Map<String, List<PlantillaAvance.Campo>> campos,
                        Map<String, String> variables, Map<String, String> variablesFila) {
    }

    public record Json(String json) {
    }

    @GET
    @Path("/plantilla")
    @Produces(MediaType.APPLICATION_JSON)
    public PlantillaAvance plantilla(@PathParam("id") long id) {
        return avance.plantilla(id);
    }

    @PUT
    @Path("/plantilla")
    @Produces(MediaType.APPLICATION_JSON)
    public PlantillaAvance guardarPlantilla(@PathParam("id") long id, PlantillaAvance plantilla) {
        return avance.guardarPlantilla(id, plantilla);
    }

    @GET
    @Path("/plantilla/ayuda")
    @Produces(MediaType.APPLICATION_JSON)
    public Ayuda ayuda() {
        Map<String, List<PlantillaAvance.Campo>> campos = new LinkedHashMap<>();
        for (PlantillaAvance.TipoBloque t : PlantillaAvance.TipoBloque.values()) {
            campos.put(t.name(), t.campos());
        }
        Map<String, String> v = new LinkedHashMap<>();
        v.put("operacion", "Nombre de la operación");
        v.put("fecha", "Fecha del avance (2026-12-23)");
        v.put("hora", "Hora del avance (10:30)");
        v.put("campanas", "Nombres de las campañas del avance");
        v.put("total_cargados", "Registros cargados en total");
        v.put("total_pendientes", "Registros pendientes en total");
        v.put("total_gestionados", "Registros gestionados en total");
        v.put("total_porcentaje", "% gestionado en total");
        v.put("coordinadores", "Coordinadores del mensaje, etiquetados (@)");
        v.put("coordinador", "Coordinador del mensaje, etiquetado (@); solo con un mensaje por coordinador");
        v.put("parte", "\" · parte 1 de 3\" cuando el mensaje se parte; si no, vacío");
        Map<String, String> f = new LinkedHashMap<>();
        f.put("lista_campanas", "Filas de campañas: id, campana, tipo, cargados, pendientes, gestionados, porcentaje, es_total, peso");
        f.put("lista_asesores", "Filas de asesores (bases asignadas): ext, nombre, coordinador, cargados, pendientes, gestionados, porcentaje");
        f.put("lista_free", "Filas de asesores (bases free): ext, nombre, coordinador, gestionados, participacion");
        f.put("lista_coordinadores", "Filas de coordinadores: coordinador (@), coordinador_nombre, agentes, cargados, pendientes, gestionados, porcentaje, gestionados_free");
        f.put("color / color_texto", "En cada fila: color del % para la celda (style) y para el texto (color)");
        f.put("hay_campanas, hay_asesores, hay_free, hay_coordinadores", "Para \"$when\": si esa tabla tiene filas en este mensaje");
        return new Ayuda(PlantillaAvance.porDefecto(), campos, v, f);
    }

    @POST
    @Path("/plantilla/json-avanzado")
    @Produces(MediaType.APPLICATION_JSON)
    public Json jsonAvanzado(PlantillaAvance plantilla) {
        return new Json(ServicioAvance.jsonDesdeVisual(plantilla));
    }

    @POST
    @Path("/plantilla/vista-previa")
    @Produces(MediaType.APPLICATION_JSON)
    public ServicioAvance.VistaPrevia vistaPrevia(@PathParam("id") long id, PlantillaAvance plantilla) {
        return avance.vistaPrevia(id, plantilla);
    }

    @POST
    @Path("/plantilla/prueba")
    @Produces(MediaType.APPLICATION_JSON)
    public ServicioAvance.Prueba prueba(@PathParam("id") long id, PlantillaAvance plantilla) throws InterruptedException {
        return avance.prueba(id, plantilla);
    }

    @GET
    @Path("/coordinadores")
    @Produces(MediaType.APPLICATION_JSON)
    public List<String> coordinadores(@PathParam("id") long id) {
        return avance.coordinadores(id);
    }

    @POST
    @Path("/teams")
    @Produces(MediaType.APPLICATION_JSON)
    public ServicioAvance.Envio teams(@PathParam("id") long id, Seleccion seleccion) throws InterruptedException {
        return avance.enviarTeams(id, seleccion == null ? List.of() : seleccion.ids(), false);
    }
}
