package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.desconexiones.ServicioDesconexiones;
import com.covinoc.wolkvox.desconexiones.ServicioDesconexiones.VistaDesconexion;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.List;

/** Avisos de desconexión pendientes de hoy en todas las operaciones (la campana de la barra superior). */
@Path("/api/desconexiones/pendientes")
@Produces(MediaType.APPLICATION_JSON)
public class DesconexionesPendientesRecurso {

    @Inject
    ServicioDesconexiones desconexiones;

    @GET
    public List<VistaDesconexion> pendientes() {
        return desconexiones.pendientesHoy();
    }
}
