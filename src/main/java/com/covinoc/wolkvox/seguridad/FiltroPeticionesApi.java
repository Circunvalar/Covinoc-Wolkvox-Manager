package com.covinoc.wolkvox.seguridad;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.resteasy.reactive.server.ServerRequestFilter;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Las peticiones que cambian datos deben traer la cabecera {@value #CABECERA}: {@value #VALOR}.
 * Un sitio web ajeno no puede agregar cabeceras propias sin permiso (CORS), así que esto evita
 * que otra página abierta en el navegador use la sesión del usuario para hacer cambios (CSRF).
 * <p>
 * Se usa el valor estándar "XMLHttpRequest" porque además le indica al inicio de sesión (OIDC)
 * que es una llamada de la página: si la sesión venció responde 499 en vez de redirigir a
 * Microsoft, y la página recarga para volver a iniciar sesión.
 */
public class FiltroPeticionesApi {

    public static final String CABECERA = "X-Requested-With";
    public static final String VALOR = "XMLHttpRequest";
    private static final Set<String> METODOS_SEGUROS = Set.of("GET", "HEAD", "OPTIONS");

    @ServerRequestFilter
    public Optional<Response> verificar(ContainerRequestContext peticion) {
        if (METODOS_SEGUROS.contains(peticion.getMethod()) || VALOR.equals(peticion.getHeaderString(CABECERA))) {
            return Optional.empty();
        }
        return Optional.of(Response.status(Response.Status.FORBIDDEN)
                .type(MediaType.APPLICATION_JSON_TYPE)
                .entity(Map.of("mensaje", "Petición rechazada por seguridad: usa la página de la aplicación."))
                .build());
    }
}
