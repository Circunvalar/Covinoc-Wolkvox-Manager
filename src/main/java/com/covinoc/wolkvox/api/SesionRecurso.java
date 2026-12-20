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
import org.eclipse.microprofile.jwt.JsonWebToken;

/** Quién está usando la página (para mostrarlo en la barra superior). */
@Path("/api/sesion")
@Produces(MediaType.APPLICATION_JSON)
public class SesionRecurso {

    /**
     * @param loginActivo si la aplicación exige inicio de sesión
     * @param usuario     correo (cuenta de Microsoft), o null sin inicio de sesión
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
        if (identidad.isAnonymous()) {
            return new Sesion(config.seguridad().login() || local, null, "Modo local (sin inicio de sesión)", null,
                    local, null, !local && !config.seguridad().login(), false, false);
        }
        if (local) {
            String usuario = identidad.getPrincipal().getName();
            return new Sesion(true, usuario, String.valueOf(identidad.<Object>getAttribute(MecanismoSesionLocal.ATRIBUTO_NOMBRE)),
                    null, true, identidad.hasRole(Rol.ADMIN.name()) ? Rol.ADMIN.name() : Rol.OPERADOR.name(),
                    identidad.hasRole(Rol.ADMIN.name()),
                    Boolean.TRUE.equals(identidad.getAttribute(MecanismoSesionLocal.ATRIBUTO_MAESTRO)),
                    Boolean.TRUE.equals(identidad.getAttribute(MecanismoSesionLocal.ATRIBUTO_CAMBIAR_CLAVE)));
        }
        String usuario = identidad.getPrincipal().getName();
        String nombre = usuario;
        if (identidad.getPrincipal() instanceof JsonWebToken jwt && jwt.getClaim("name") != null) {
            nombre = jwt.getClaim("name").toString();
        }
        return new Sesion(config.seguridad().login(), usuario, nombre, config.seguridad().login() ? "/salir" : null,
                false, null, false, false, false);
    }
}
