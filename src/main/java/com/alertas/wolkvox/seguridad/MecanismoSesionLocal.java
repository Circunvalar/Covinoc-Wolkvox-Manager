package com.alertas.wolkvox.seguridad;

import io.quarkus.security.identity.IdentityProviderManager;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.identity.request.AuthenticationRequest;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.vertx.http.runtime.security.ChallengeData;
import io.quarkus.vertx.http.runtime.security.HttpAuthenticationMechanism;
import io.smallrye.mutiny.Uni;
import io.vertx.core.http.Cookie;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.Optional;
import java.util.Set;

/**
 * Inicio de sesión local: lee la cookie de sesión en cada petición. Si no hay sesión, la página
 * se redirige a /login.html y las llamadas a /api reciben 401.
 * <p>
 * Solo actúa si {@code alertas.seguridad.login-local} está activo y no se usa el inicio de
 * sesión de Microsoft.
 */
@ApplicationScoped
public class MecanismoSesionLocal implements HttpAuthenticationMechanism {

    public static final String ATRIBUTO_NOMBRE = "nombre";
    public static final String ATRIBUTO_CAMBIAR_CLAVE = "debeCambiarClave";
    public static final String ATRIBUTO_MAESTRO = "maestro";

    @Inject
    ServicioUsuarios usuarios;

    @Inject
    SesionesLocales sesiones;

    @Override
    public Uni<SecurityIdentity> authenticate(RoutingContext contexto, IdentityProviderManager proveedores) {
        if (!usuarios.activo()) {
            return Uni.createFrom().optional(Optional.empty());
        }
        Cookie cookie = contexto.request().getCookie(SesionesLocales.COOKIE);
        if (cookie == null) {
            return Uni.createFrom().optional(Optional.empty());
        }
        return Uni.createFrom().optional(sesiones.validar(cookie.getValue()).map(MecanismoSesionLocal::identidad));
    }

    static SecurityIdentity identidad(Usuario u) {
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(u.usuario()))
                .addRole(u.rol().name())
                .addAttribute(ATRIBUTO_NOMBRE, u.nombre())
                .addAttribute(ATRIBUTO_CAMBIAR_CLAVE, u.debeCambiarClave())
                .addAttribute(ATRIBUTO_MAESTRO, u.maestro())
                .build();
    }

    @Override
    public Uni<ChallengeData> getChallenge(RoutingContext contexto) {
        if (!usuarios.activo()) {
            return Uni.createFrom().optional(Optional.empty());
        }
        String ruta = contexto.normalizedPath();
        if (ruta.startsWith("/api/")) {
            return Uni.createFrom().item(new ChallengeData(401, null, null));
        }
        return Uni.createFrom().item(new ChallengeData(302, "Location", "/login.html"));
    }

    @Override
    public Set<Class<? extends AuthenticationRequest>> getCredentialTypes() {
        return Set.of();
    }
}
