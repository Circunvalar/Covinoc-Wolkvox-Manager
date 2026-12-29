package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.bitacora.ServicioBitacora;
import com.covinoc.wolkvox.bitacora.VistaFila;
import com.covinoc.wolkvox.cargue.ServicioCargue;
import com.covinoc.wolkvox.cargue.SolicitudCargue;
import com.covinoc.wolkvox.cargue.VistaBase;
import com.covinoc.wolkvox.error.ValidacionException;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;

import java.util.List;

/** Cargue de listas de una operación: carpeta de bases, bases validadas y cargue. */
@Path("/api/operaciones/{id}/cargue")
public class CargueRecurso {

    public record Estado(String carpeta, List<VistaBase> bases, String aviso, List<VistaFila> filasHoy, boolean cargando) {
    }

    public record Carpeta(String carpeta) {
    }

    public record Pedido(List<SolicitudCargue> bases) {
    }

    @Inject
    ServicioCargue cargue;

    @Inject
    ServicioBitacora bitacora;

    @GET
    public Estado estado(@PathParam("id") long id) {
        String carpeta = cargue.carpeta(id);
        List<VistaBase> bases = List.of();
        String aviso = null;
        if (carpeta == null || carpeta.isBlank()) {
            aviso = "Escoge la carpeta donde quedan las bases .csv de esta operación.";
        } else {
            try {
                bases = cargue.bases(id);
                if (bases.isEmpty()) {
                    aviso = "La carpeta no tiene archivos .csv.";
                }
            } catch (ValidacionException e) {
                aviso = e.getMessage();
            }
        }
        return new Estado(carpeta, bases, aviso, bitacora.filasHoy(id), cargue.ocupada(id));
    }

    @PUT
    @Path("/carpeta")
    public Estado carpeta(@PathParam("id") long id, Carpeta datos) {
        cargue.guardarCarpeta(id, datos == null ? null : datos.carpeta());
        return estado(id);
    }

    @POST
    public Estado cargar(@PathParam("id") long id, Pedido pedido) {
        cargue.cargar(id, pedido == null ? null : pedido.bases());
        return estado(id);
    }
}
