package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.desconexiones.ServicioDesconexiones;
import com.covinoc.wolkvox.desconexiones.ServicioDesconexiones.VistaDesconexion;
import com.covinoc.wolkvox.error.AlertasException;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.List;

/** Avisos de desconexión y la decisión del analista. */
@Path("/api/operaciones/{id}/desconexiones")
@Produces(MediaType.APPLICATION_JSON)
public class DesconexionesRecurso {

    /** Lo que manda la página al aprobar una excepción. */
    public record Aprobacion(String motivo) {
    }

    @Inject
    ServicioDesconexiones desconexiones;

    @GET
    public List<VistaDesconexion> deHoy(@PathParam("id") long id) {
        return desconexiones.deHoy(id);
    }

    @POST
    @Path("/{desconexionId}/aprobar")
    public VistaDesconexion aprobar(@PathParam("id") long id, @PathParam("desconexionId") long desconexionId, Aprobacion a) {
        return desconexiones.aprobar(id, desconexionId, a == null ? null : a.motivo());
    }

    @POST
    @Path("/{desconexionId}/reportar")
    public VistaDesconexion reportar(@PathParam("id") long id, @PathParam("desconexionId") long desconexionId)
            throws AlertasException, InterruptedException {
        return desconexiones.reportar(id, desconexionId);
    }
}
