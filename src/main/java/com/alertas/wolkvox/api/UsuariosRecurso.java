package com.alertas.wolkvox.api;

import com.alertas.wolkvox.error.NoEncontradoException;
import com.alertas.wolkvox.seguridad.ServicioUsuarios;
import com.alertas.wolkvox.seguridad.ServicioUsuarios.CambioUsuario;
import com.alertas.wolkvox.seguridad.ServicioUsuarios.NuevoUsuario;
import com.alertas.wolkvox.seguridad.ServicioUsuarios.VistaUsuario;
import jakarta.annotation.security.RolesAllowed;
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
import jakarta.ws.rs.core.Response;

import java.util.List;

/** Administración de usuarios del inicio de sesión local. Solo para administradores. */
@Path("/api/usuarios")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed("ADMIN")
public class UsuariosRecurso {

    @Inject
    ServicioUsuarios usuarios;

    public record ClaveTemporal(String clave) {
    }

    @GET
    public List<VistaUsuario> listar() {
        exigirActivo();
        return usuarios.listar();
    }

    @POST
    public Response crear(NuevoUsuario datos) {
        exigirActivo();
        return Response.status(Response.Status.CREATED).entity(usuarios.crear(datos)).build();
    }

    @PUT
    @Path("/{usuario}")
    public VistaUsuario actualizar(@PathParam("usuario") String usuario, CambioUsuario cambio) {
        exigirActivo();
        return usuarios.actualizar(usuario, cambio);
    }

    @POST
    @Path("/{usuario}/clave")
    public VistaUsuario restablecerClave(@PathParam("usuario") String usuario, ClaveTemporal datos) {
        exigirActivo();
        return usuarios.restablecerClave(usuario, datos == null ? null : datos.clave());
    }

    @DELETE
    @Path("/{usuario}")
    public Response eliminar(@PathParam("usuario") String usuario) {
        exigirActivo();
        usuarios.eliminar(usuario);
        return Response.noContent().build();
    }

    private void exigirActivo() {
        if (!usuarios.activo()) {
            throw new NoEncontradoException("El inicio de sesión local no está activo.");
        }
    }
}
