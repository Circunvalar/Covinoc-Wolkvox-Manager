package com.alertas.wolkvox.api;

import com.alertas.wolkvox.skills.ServicioSkills;
import com.alertas.wolkvox.skills.ServicioSkills.EstadoSkills;
import com.alertas.wolkvox.skills.ServicioSkills.ResultadoBusqueda;
import com.alertas.wolkvox.skills.ServicioSkills.ResultadoMapeo;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.List;

/** Skills de una operación: el filtro principal de las alertas. */
@Path("/api/operaciones/{id}/skills")
@Produces(MediaType.APPLICATION_JSON)
public class SkillsRecurso {

    @Inject
    ServicioSkills skills;

    public record Busqueda(String skill, boolean forzar) {
    }

    public record Seleccion(List<String> skills) {
    }

    public record Quitar(String skill) {
    }

    @GET
    public EstadoSkills estado(@PathParam("id") long id) {
        return skills.estado(id);
    }

    /** Escribe una skill: se busca en la planta y en Wolkvox y queda como filtro si se encuentra. */
    @POST
    @Path("/buscar")
    @Consumes(MediaType.APPLICATION_JSON)
    public ResultadoBusqueda buscar(@PathParam("id") long id, Busqueda busqueda) throws InterruptedException {
        return skills.buscar(id, busqueda == null ? null : busqueda.skill(), busqueda != null && busqueda.forzar());
    }

    /** Consulta en Wolkvox las skills de todos los agentes de la planta activa. */
    @POST
    @Path("/mapear")
    public ResultadoMapeo mapear(@PathParam("id") long id) throws InterruptedException {
        return skills.mapear(id);
    }

    @PUT
    @Path("/seleccion")
    @Consumes(MediaType.APPLICATION_JSON)
    public EstadoSkills seleccionar(@PathParam("id") long id, Seleccion seleccion) {
        return skills.seleccionar(id, seleccion == null || seleccion.skills() == null ? List.of() : seleccion.skills());
    }

    @POST
    @Path("/quitar")
    @Consumes(MediaType.APPLICATION_JSON)
    public EstadoSkills quitar(@PathParam("id") long id, Quitar quitar) {
        return skills.quitar(id, quitar == null ? null : quitar.skill());
    }
}
