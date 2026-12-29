package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.campanas.CampanaWolkvox;
import com.covinoc.wolkvox.campanas.ServicioCampanas;
import com.covinoc.wolkvox.campanas.VistaCampana;
import com.covinoc.wolkvox.error.FuenteDatosException;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.ResponseStatus;

import java.util.List;

/** Campañas registradas en una operación: listar, buscar en Wolkvox, agregar y quitar. */
@Path("/api/operaciones/{id}/campanas")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class CampanasRecurso {

    public record NuevaCampana(String campaignId) {
    }

    public record Marcacion(String tipo) {
    }

    public record Activa(boolean activa) {
    }

    @jakarta.ws.rs.PUT
    @Path("/{campanaId}/marcacion")
    public VistaCampana marcacion(@PathParam("id") long id, @PathParam("campanaId") long campanaId, Marcacion datos) {
        return campanas.cambiarMarcacion(id, campanaId, datos == null ? null : datos.tipo());
    }

    @jakarta.ws.rs.PUT
    @Path("/{campanaId}/activa")
    public VistaCampana activa(@PathParam("id") long id, @PathParam("campanaId") long campanaId, Activa datos) {
        return campanas.marcarActiva(id, campanaId, datos != null && datos.activa());
    }

    @Inject
    ServicioCampanas campanas;

    @GET
    public List<VistaCampana> listar(@PathParam("id") long id) {
        return campanas.listar(id);
    }

    /** Campañas de Wolkvox para el token de la operación que aún no están registradas. */
    @GET
    @Path("/wolkvox")
    public List<CampanaWolkvox> disponibles(@PathParam("id") long id) throws FuenteDatosException, InterruptedException {
        return campanas.disponibles(id);
    }

    @GET
    @Path("/wolkvox/{campaignId}")
    public CampanaWolkvox consultar(@PathParam("id") long id, @PathParam("campaignId") String campaignId)
            throws FuenteDatosException, InterruptedException {
        return campanas.consultar(id, campaignId);
    }

    @POST
    @ResponseStatus(201)
    public VistaCampana agregar(@PathParam("id") long id, NuevaCampana datos) throws FuenteDatosException, InterruptedException {
        return campanas.agregar(id, datos == null ? null : datos.campaignId());
    }

    @DELETE
    @Path("/{campanaId}")
    public void quitar(@PathParam("id") long id, @PathParam("campanaId") long campanaId) {
        campanas.quitar(id, campanaId);
    }
}
