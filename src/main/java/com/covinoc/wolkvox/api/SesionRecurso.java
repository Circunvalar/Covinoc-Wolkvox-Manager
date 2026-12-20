package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.seguridad.MecanismoSesionLocal;
import com.covinoc.wolkvox.seguridad.Rol;
import com.covinoc.wolkvox.seguridad.ServicioUsuarios;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** Quién está usando la página (para mostrarlo en la barra superior). */
@Path("/api/sesion")
@Produces(MediaType.APPLICATION_JSON)
public class SesionRecurso {

    /**
     * @param loginActivo si la aplicación exige inicio de sesión
     * @param usuario     usuario que inició sesión, o null sin inicio de sesión
     * @param nombre      nombre para mostrar
     * @param urlSalir    dirección para cerrar sesión, o null si no aplica
     */
    public record Sesion(boolean loginActivo, String usuario, String nombre, String urlSalir, boolean loginLocal,
                         String rol, boolean esAdmin, boolean maestro, boolean debeCambiarClave) {
    }

    @Inject
    SecurityIdentity identidad;

    @Inject
    ConfigAlertas config;

    @Inject
    ServicioUsuarios usuarios;

    @GET
    public Sesion sesion() {
        boolean local = usuarios.activo();
        if (identidad.isAnonymous() || !local) {
            return new Sesion(local, null, "Modo local (sin inicio de sesión)", null, local, null, !local, false, false);
        }
        String usuario = identidad.getPrincipal().getName();
        Object nombre = identidad.getAttribute(MecanismoSesionLocal.ATRIBUTO_NOMBRE);
        return new Sesion(true, usuario, nombre == null ? usuario : nombre.toString(), null, true,
                identidad.hasRole(Rol.ADMIN.name()) ? Rol.ADMIN.name() : Rol.OPERADOR.name(),
                identidad.hasRole(Rol.ADMIN.name()),
                Boolean.TRUE.equals(identidad.getAttribute(MecanismoSesionLocal.ATRIBUTO_MAESTRO)),
                Boolean.TRUE.equals(identidad.getAttribute(MecanismoSesionLocal.ATRIBUTO_CAMBIAR_CLAVE)));
    }
}
