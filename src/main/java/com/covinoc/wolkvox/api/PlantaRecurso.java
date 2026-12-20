package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.planta.ColumnasPlanta;
import com.covinoc.wolkvox.planta.ServicioPlanta;
import com.covinoc.wolkvox.planta.ServicioPlanta.EstadoPlanta;
import com.covinoc.wolkvox.planta.ServicioPlanta.PruebaBaseDatos;
import com.covinoc.wolkvox.planta.OrigenPlanta;
import com.covinoc.wolkvox.error.AlertasException;
import com.covinoc.wolkvox.error.ValidacionException;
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
import org.jboss.resteasy.reactive.RestForm;
import org.jboss.resteasy.reactive.multipart.FileUpload;

import java.io.IOException;
import java.nio.file.Files;

/** Planta activa de la campaña (agente -> coordinador y skills): subir, ver, descargar y elegir el origen. */
@Path("/api/operaciones/{id}/planta")
@Produces(MediaType.APPLICATION_JSON)
public class PlantaRecurso {

    @Inject
    ServicioPlanta planta;

    @GET
    public EstadoPlanta obtener(@PathParam("id") long id) {
        return planta.obtener(id);
    }

    @POST
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public EstadoPlanta subir(@PathParam("id") long id,
                                @RestForm("archivo") FileUpload archivo,
                                @RestForm("columnaId") String columnaId,
                                @RestForm("columnaNombre") String columnaNombre,
                                @RestForm("columnaCoordinador") String columnaCoordinador,
                                @RestForm("columnaCorreo") String columnaCorreo,
                                @RestForm("columnaSkills") String columnaSkills,
                                @RestForm("hoja") String hoja) throws AlertasException, IOException {
        if (archivo == null) {
            throw new ValidacionException("Elige el archivo Excel de la planta activa.");
        }
        return planta.importar(id, archivo.fileName(), Files.readAllBytes(archivo.uploadedFile()),
                new ColumnasPlanta(columnaId, columnaNombre, columnaCoordinador, columnaCorreo, columnaSkills), hoja);
    }

    /** Cambia de dónde se toma la planta: {"origen": "ARCHIVO" | "BASE_DATOS"}. */
    @PUT
    @Path("/origen")
    @Consumes(MediaType.APPLICATION_JSON)
    public EstadoPlanta origen(@PathParam("id") long id, CambioOrigen cambio) {
        return planta.cambiarOrigen(id, cambio == null ? null : cambio.origen());
    }

    /** Lee la planta desde la base de datos sin guardar nada. */
    @POST
    @Path("/probar-base-datos")
    public PruebaBaseDatos probar(@PathParam("id") long id) {
        return planta.probarBaseDatos(id);
    }

    public record CambioOrigen(OrigenPlanta origen) {
    }

    @GET
    @Path("/excel")
    @Produces(Descargas.XLSX)
    public Response descargar(@PathParam("id") long id) throws AlertasException {
        return Descargas.excel("planta_operacion_" + id + ".xlsx", planta.exportar(id));
    }
}
