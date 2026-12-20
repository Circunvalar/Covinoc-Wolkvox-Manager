package com.covinoc.wolkvox.seguridad;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.inject.Inject;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.util.Map;
import java.util.Optional;

/**
 * Un usuario con clave temporal (puesta por un administrador) solo puede cambiar su clave o
 * cerrar sesión hasta que la cambie.
 */
public class FiltroCambioClave {

    @Inject
    SecurityIdentity identidad;

    @ServerRequestFilter
    public Optional<Response> verificar(ContainerRequestContext peticion) {
        if (identidad.isAnonymous() || !Boolean.TRUE.equals(identidad.getAttribute(MecanismoSesionLocal.ATRIBUTO_CAMBIAR_CLAVE))) {
            return Optional.empty();
        }
        String ruta = peticion.getUriInfo().getPath();
        if (ruta.startsWith("/api/sesion") || ruta.startsWith("/api/acceso/")) {
            return Optional.empty();
        }
        return Optional.of(Response.status(Response.Status.FORBIDDEN)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(Map.of("mensaje", "Debes cambiar tu clave temporal antes de continuar."))
                .build());
    }
}
