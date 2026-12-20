package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.perfiles.ServicioPerfiles;
import com.covinoc.wolkvox.perfiles.ServicioPerfiles.PerfilesOperacion;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Los 3 perfiles de alertas de una operación. No hay forma de crear ni borrar perfiles. */
@Path("/api/operaciones/{id}/perfiles")
@Produces(MediaType.APPLICATION_JSON)
public class PerfilesRecurso {

    @Inject
    ServicioPerfiles perfiles;

    public record Nombre(String nombre) {
    }

    @GET
    public PerfilesOperacion listar(@PathParam("id") long id) {
        return perfiles.listar(id);
    }

    /** Guarda en el perfil la configuración actual (reglas, skills seleccionadas y envío a Teams). */
    @PUT
    @Path("/{numero}")
    @Consumes(MediaType.APPLICATION_JSON)
    public PerfilesOperacion guardar(@PathParam("id") long id, @PathParam("numero") int numero, Nombre datos) {
        return perfiles.guardarActual(id, numero, datos == null ? null : datos.nombre());
    }

    @POST
    @Path("/{numero}/aplicar")
    public PerfilesOperacion aplicar(@PathParam("id") long id, @PathParam("numero") int numero) {
        return perfiles.aplicar(id, numero);
    }

    @PUT
    @Path("/{numero}/nombre")
    @Consumes(MediaType.APPLICATION_JSON)
    public PerfilesOperacion renombrar(@PathParam("id") long id, @PathParam("numero") int numero, Nombre datos) {
        return perfiles.renombrar(id, numero, datos == null ? null : datos.nombre());
    }
}
