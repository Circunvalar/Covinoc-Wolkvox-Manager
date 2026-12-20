package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.operacion.DatosOperacion;
import com.covinoc.wolkvox.operacion.ResultadoConexion;
import com.covinoc.wolkvox.operacion.ServicioOperaciones;
import com.covinoc.wolkvox.operacion.VistaOperacion;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.jboss.resteasy.reactive.ResponseStatus;

import java.util.List;

/** Operaciones: listar, crear, editar, activar, borrar y probar la conexión con Wolkvox. */
@Path("/api/operaciones")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class OperacionesRecurso {

    /** Datos para probar la conexión sin guardar. */
    public record PruebaConexion(String servidorWolkvox, String token) {
    }

    public record Activacion(boolean activa) {
    }

    @Inject
    ServicioOperaciones operaciones;

    @GET
    public List<VistaOperacion> listar() {
        return operaciones.listar();
    }

    @GET
    @Path("/{id}")
    public VistaOperacion obtener(@PathParam("id") long id) {
        return operaciones.obtener(id);
    }

    @POST
    @ResponseStatus(201)
    public VistaOperacion crear(DatosOperacion datos) {
        return operaciones.crear(datos);
    }

    @PUT
    @Path("/{id}")
    public VistaOperacion actualizar(@PathParam("id") long id, DatosOperacion datos) {
        return operaciones.actualizar(id, datos);
    }

    @PUT
    @Path("/{id}/activa")
    public VistaOperacion activar(@PathParam("id") long id, Activacion activacion) {
        return operaciones.cambiarActiva(id, activacion != null && activacion.activa());
    }

    @DELETE
    @Path("/{id}")
    @ResponseStatus(204)
    public void eliminar(@PathParam("id") long id) {
        operaciones.eliminar(id);
    }

    @POST
    @Path("/probar-conexion")
    public ResultadoConexion probarNueva(PruebaConexion datos) {
        return operaciones.probarConexion(datos == null ? null : datos.servidorWolkvox(), datos == null ? null : datos.token());
    }

    @POST
    @Path("/{id}/probar-conexion")
    public ResultadoConexion probarExistente(@PathParam("id") long id, PruebaConexion datos) {
        return operaciones.probarConexion(id, datos == null ? null : datos.servidorWolkvox(), datos == null ? null : datos.token());
    }
}
