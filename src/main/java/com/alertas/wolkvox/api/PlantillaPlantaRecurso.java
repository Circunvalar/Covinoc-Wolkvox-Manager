package com.alertas.wolkvox.api;

import com.alertas.wolkvox.planta.ServicioPlanta;
import com.alertas.wolkvox.error.AlertasException;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

/** Plantilla vacía de la planta activa para descargar. */
@Path("/api/planta")
public class PlantillaPlantaRecurso {

    @Inject
    ServicioPlanta planta;

    @GET
    @Path("/plantilla")
    @Produces(Descargas.XLSX)
    public Response plantilla() throws AlertasException {
        return Descargas.excel("plantilla_planta.xlsx", planta.plantilla());
    }
}
