package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.desconexiones.ClienteSesionesWolkvox;
import com.covinoc.wolkvox.error.FuenteDatosException;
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

import java.time.Clock;
import java.time.LocalDateTime;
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
    ClienteSesionesWolkvox sesiones;

    @Inject
    ConexionOperacion conexiones;

    @Inject
    Clock reloj;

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

    /** Los agentes que iniciaron sesión hoy en Wolkvox (reporte Login - Logout). */
    @GET
    @Path("/agentes-del-dia")
    public List<AgenteDelDia> agentesDelDia(@PathParam("id") long id) throws FuenteDatosException, InterruptedException {
        ConexionOperacion.Datos op = conexiones.de(id);
        LocalDateTime ahora = LocalDateTime.now(reloj);
        return sesiones.delDia(op.servidor(), op.token(), ahora.toLocalDate(), ahora).stream()
                .map(s -> new AgenteDelDia(s.agenteId(), s.nombre(), s.documento()))
                .sorted(Comparator.comparing(AgenteDelDia::nombre, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }
}
