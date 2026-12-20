package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta;
import com.covinoc.wolkvox.tarjeta.PlantillasOperaciones;
import com.covinoc.wolkvox.tarjeta.PlantillasOperaciones.ResultadoPrueba;
import com.covinoc.wolkvox.tarjeta.PlantillasOperaciones.VistaPrevia;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Tarjeta de Teams de una operación: guardar, vista previa en vivo y prueba de envío. */
@Path("/api/operaciones/{id}/tarjeta")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class TarjetaRecurso {

    @Inject
    PlantillasOperaciones plantillas;

    @GET
    public PlantillaTarjeta obtener(@PathParam("id") long id) {
        return plantillas.obtener(id);
    }

    @PUT
    public PlantillaTarjeta guardar(@PathParam("id") long id, PlantillaTarjeta plantilla) {
        return plantillas.guardar(id, plantilla);
    }

    @POST
    @Path("/vista-previa")
    public VistaPrevia vistaPrevia(@PathParam("id") long id, PlantillaTarjeta plantilla) {
        return plantillas.vistaPrevia(id, plantilla);
    }

    @POST
    @Path("/prueba")
    public ResultadoPrueba prueba(@PathParam("id") long id, PlantillaTarjeta plantilla) {
        return plantillas.enviarPrueba(id, plantilla);
    }
}
