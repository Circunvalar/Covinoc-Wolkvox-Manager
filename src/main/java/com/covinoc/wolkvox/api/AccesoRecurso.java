package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.seguridad.ServicioUsuarios;
import com.covinoc.wolkvox.seguridad.SesionesLocales;
import com.covinoc.wolkvox.seguridad.Usuario;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.jboss.logging.Logger;

/**
 * Inicio de sesión local (usuario maestro del .env y usuarios del archivo). Estas rutas son
 * públicas: la página de inicio de sesión las usa antes de tener sesión.
 */
@Path("/api/acceso")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AccesoRecurso {

    private static final Logger LOG = Logger.getLogger("auditoria");

    @Inject
    ServicioUsuarios usuarios;

    @Inject
    SesionesLocales sesiones;

    @Inject
    SecurityIdentity identidad;

    @Context
    UriInfo uri;

    public record Credenciales(String usuario, String clave) {
    }

    public record CambioClave(String actual, String nueva) {
    }

    public record Estado(boolean activo, boolean maestroConfigurado) {
    }

    public record Ingreso(String usuario, String nombre, boolean debeCambiarClave) {
    }

    @GET
    @Path("/estado")
    public Estado estado() {
        return new Estado(usuarios.activo(), usuarios.maestroConfigurado());
    }

    @POST
    @Path("/entrar")
    public Response entrar(Credenciales datos) {
        exigirActivo();
        if (!usuarios.maestroConfigurado()) {
            throw new ValidacionException("Falta configurar el usuario maestro (ALERTAS_ADMIN_USUARIO y ALERTAS_ADMIN_CLAVE "
                    + "en el archivo .env). Pídeselo a quien administra la aplicación.");
        }
        String usuario = datos == null ? null : datos.usuario();
        Usuario u = usuarios.autenticar(usuario, datos == null ? null : datos.clave()).orElseThrow(() -> {
            LOG.warnf("usuario=%s accion=inicio-sesion-fallido", usuario == null ? "" : usuario.trim());
            return new ValidacionException("Usuario o clave incorrectos.");
        });
        LOG.infof("usuario=%s accion=inicio-sesion", u.usuario());
        return Response.ok(new Ingreso(u.usuario(), u.nombre(), u.debeCambiarClave()))
                .cookie(cookie(sesiones.crear(u), sesiones.duracionSegundos()))
                .build();
    }

    @POST
    @Path("/salir")
    public Response salir() {
        if (!identidad.isAnonymous()) {
            LOG.infof("usuario=%s accion=cerrar-sesion", identidad.getPrincipal().getName());
        }
        return Response.noContent().cookie(cookie("", 0)).build();
    }

    /** Cambia la clave del usuario que tiene la sesión y renueva la sesión. */
    @POST
    @Path("/clave")
    public Response cambiarClave(CambioClave datos) {
        exigirActivo();
        if (identidad.isAnonymous()) {
            return Response.status(Response.Status.UNAUTHORIZED).build();
        }
        Usuario u = usuarios.cambiarPropiaClave(identidad.getPrincipal().getName(),
                datos == null ? null : datos.actual(), datos == null ? null : datos.nueva());
        return Response.ok(new Ingreso(u.usuario(), u.nombre(), false))
                .cookie(cookie(sesiones.crear(u), sesiones.duracionSegundos()))
                .build();
    }

    private void exigirActivo() {
        if (!usuarios.activo()) {
            throw new NoEncontradoException("El inicio de sesión local no está activo.");
        }
    }

    private NewCookie cookie(String valor, int segundos) {
        return new NewCookie.Builder(SesionesLocales.COOKIE)
                .value(valor)
                .path("/")
                .maxAge(segundos)
                .httpOnly(true)
                .secure("https".equalsIgnoreCase(uri.getBaseUri().getScheme()))
                .sameSite(NewCookie.SameSite.STRICT)
                .build();
    }
}
