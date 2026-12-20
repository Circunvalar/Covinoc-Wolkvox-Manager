package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.error.AlertasException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.reglas.ServicioReglas;
import com.covinoc.wolkvox.reglas.ServicioReglas.ReglasOperacion;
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

/** Reglas de tiempo (alertas) de una operación. */
@Path("/api/operaciones/{id}/reglas")
@Produces(MediaType.APPLICATION_JSON)
public class ReglasRecurso {

    @Inject
    ServicioReglas reglas;

    @GET
    public ReglasOperacion obtener(@PathParam("id") long id) {
        return reglas.obtener(id);
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public ReglasOperacion guardar(@PathParam("id") long id, ReglasOperacion datos) {
        return reglas.guardar(id, datos);
    }

    @GET
    @Path("/excel")
    @Produces(Descargas.XLSX)
    public Response exportar(@PathParam("id") long id) throws AlertasException {
        return Descargas.excel("reglas_operacion_" + id + ".xlsx", reglas.exportarExcel(id));
    }

    @POST
    @Path("/excel")
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    public ReglasOperacion importar(@PathParam("id") long id, @RestForm("archivo") FileUpload archivo)
            throws AlertasException, IOException {
        if (archivo == null) {
            throw new ValidacionException("Elige el archivo Excel de reglas.");
        }
        return reglas.importarExcel(id, Files.readAllBytes(archivo.uploadedFile()), archivo.fileName());
    }
}
