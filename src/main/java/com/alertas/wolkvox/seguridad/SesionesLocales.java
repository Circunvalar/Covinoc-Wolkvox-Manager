package com.alertas.wolkvox.seguridad;

import com.alertas.wolkvox.config.ConfigAlertas;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.Optional;

/**
 * Cookie de la sesión local. Su contenido (usuario, vencimiento y un sello del usuario) va
 * cifrado y autenticado con AES-GCM usando la clave maestra, así no se puede leer ni falsificar.
 * Si el usuario cambia de clave, se desactiva o cambia de rol, el sello cambia y las sesiones
 * abiertas dejan de servir.
 */
@ApplicationScoped
public class SesionesLocales {

    public static final String COOKIE = "alertas_sesion";
    private static final String VERSION = "s1";

    @Inject
    CifradoSecretos cifrado;

    @Inject
    ServicioUsuarios usuarios;

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    public int duracionSegundos() {
        return Math.max(1, config.seguridad().horasSesion()) * 3600;
    }

    public String crear(Usuario u) {
        long vence = reloj.instant().getEpochSecond() + duracionSegundos();
        String contenido = VERSION + "|" + u.usuario() + "|" + vence + "|" + u.sello();
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(cifrado.cifrar(contenido).getBytes(StandardCharsets.UTF_8));
    }

    /** Usuario de la cookie, si es válida, no venció y el usuario sigue activo y sin cambios. */
    public Optional<Usuario> validar(String valor) {
        if (valor == null || valor.isBlank() || valor.length() > 2000) {
            return Optional.empty();
        }
        String[] partes;
        try {
            String guardado = new String(Base64.getUrlDecoder().decode(valor), StandardCharsets.UTF_8);
            partes = cifrado.descifrar(guardado).split("\\|");
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        if (partes.length != 4 || !VERSION.equals(partes[0])) {
            return Optional.empty();
        }
        long vence;
        try {
            vence = Long.parseLong(partes[2]);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        if (vence < reloj.instant().getEpochSecond()) {
            return Optional.empty();
        }
        return usuarios.buscarActivo(partes[1]).filter(u -> u.sello().equals(partes[3]));
    }
}
