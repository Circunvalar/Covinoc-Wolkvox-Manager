package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.desconexiones.ServicioDesconexiones;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones.NuevaExcepcion;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones.VistaExcepcion;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.Comparator;
import java.util.List;

/** Excepciones del día de una operación y los agentes que se pueden elegir. */
@Path("/api/operaciones/{id}")
@Produces(MediaType.APPLICATION_JSON)
public class ExcepcionesRecurso {

    /** Agente que inició sesión hoy (para elegirlo en una excepción). */
    public record AgenteDelDia(String agenteId, String nombre, String documento) {
    }

    @Inject
    ServicioExcepciones excepciones;

    @Inject
    ServicioDesconexiones desconexiones;

    @Inject
    ConexionOperacion conexiones;

    @GET
    @Path("/excepciones")
    public List<VistaExcepcion> deHoy(@PathParam("id") long id) {
        return excepciones.deHoy(id);
    }

    @POST
    @Path("/excepciones")
    public VistaExcepcion crear(@PathParam("id") long id, NuevaExcepcion nueva) {
        return excepciones.crear(id, nueva);
    }

    @POST
    @Path("/excepciones/{excepcionId}/desactivar")
    public VistaExcepcion desactivar(@PathParam("id") long id, @PathParam("excepcionId") long excepcionId) {
        return excepciones.desactivar(id, excepcionId);
    }

    /** Los agentes vistos hoy en el tiempo real de los reportes de la operación. */
    @GET
    @Path("/agentes-del-dia")
    public List<AgenteDelDia> agentesDelDia(@PathParam("id") long id) {
        conexiones.de(id); // la operación existe
        return desconexiones.vistosHoy(id).stream()
                .map(a -> new AgenteDelDia(a.id(), a.nombreVisible(), null))
                .sorted(Comparator.comparing(AgenteDelDia::nombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
