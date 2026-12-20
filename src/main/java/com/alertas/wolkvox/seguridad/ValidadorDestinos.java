package com.alertas.wolkvox.seguridad;

import com.alertas.wolkvox.config.ConfigAlertas;
import com.alertas.wolkvox.error.ValidacionException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Controla a dónde puede conectarse el servidor con datos que escribe el usuario. Evita que
 * alguien use la aplicación para hacer peticiones a direcciones internas (SSRF) en la nube:
 * <ul>
 *   <li>el servidor de Wolkvox solo puede ser un código (letras, números, guiones);</li>
 *   <li>el enlace de Teams debe ser https y de un dominio permitido.</li>
 * </ul>
 */
@ApplicationScoped
public class ValidadorDestinos {

    private static final Set<String> HOSTS_LOCALES = Set.of("localhost", "127.0.0.1");

    @Inject
    ConfigAlertas config;

    public String validarServidor(String servidor) {
        String s = servidor == null ? "" : servidor.trim();
        if (!s.matches("[A-Za-z0-9-]{1,20}")) {
            throw new ValidacionException("El servidor de Wolkvox debe ser el código de tu operación (letras, números o "
                    + "guiones; ej. 0042). Es lo que va en https://wv{servidor}.wolkvox.com");
        }
        return s;
    }

    public URI urlWolkvox(String servidor) {
        String url = config.wolkvox().url().replace("{servidor}", validarServidor(servidor));
        URI uri = URI.create(url);
        if (!"https".equals(uri.getScheme()) && !esLocalPermitido(uri)) {
            throw new ValidacionException("La URL de Wolkvox debe usar https.");
        }
        return uri;
    }

    /** URL de otra API de Wolkvox configurada (no viene de la página), con {servidor} reemplazado. */
    public URI urlWolkvox(String plantilla, String servidor) {
        URI uri;
        try {
            uri = URI.create(plantilla.trim().replace("{servidor}", validarServidor(servidor)));
        } catch (IllegalArgumentException e) {
            throw new ValidacionException("La URL de Wolkvox configurada no es válida.");
        }
        if (!"https".equals(uri.getScheme()) && !esLocalPermitido(uri)) {
            throw new ValidacionException("La URL de Wolkvox debe usar https.");
        }
        return uri;
    }

    public URI validarWebhook(String url) {
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            throw new ValidacionException("El enlace de Teams no es una URL válida.");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (esLocalPermitido(uri)) {
            return uri;
        }
        boolean permitido = config.teams().dominiosPermitidos().stream()
                .map(d -> d.trim().toLowerCase(Locale.ROOT))
                .anyMatch(d -> host.equals(d) || host.endsWith("." + d));
        if (!"https".equals(uri.getScheme()) || !permitido) {
            throw new ValidacionException("El enlace de Teams debe empezar por https:// y ser de Teams/Power Automate ("
                    + String.join(", ", config.teams().dominiosPermitidos()) + "). Se crea en el canal: "
                    + "… > Workflows > \"Post to a channel when a webhook request is received\".");
        }
        return uri;
    }

    /**
     * URL de una consulta de skills: la plantilla viene de la configuración (no de la página) y
     * los valores ({agente}, {skill}) se codifican para que no puedan cambiar la dirección.
     */
    public URI urlSkills(String plantilla, String servidor, String marca, String valor) {
        String url = plantilla.replace("{servidor}", validarServidor(servidor))
                .replace(marca, URLEncoder.encode(valor.trim(), StandardCharsets.UTF_8).replace("+", "%20"));
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new ValidacionException("La URL de skills configurada no es válida. Revisa alertas.wolkvox.url-skills-*.");
        }
        if (!"https".equals(uri.getScheme()) && !esLocalPermitido(uri)) {
            throw new ValidacionException("La URL de skills de Wolkvox debe usar https.");
        }
        return uri;
    }

    private boolean esLocalPermitido(URI uri) {
        return config.permitirServiciosLocales() && uri.getHost() != null
                && HOSTS_LOCALES.contains(uri.getHost().toLowerCase(Locale.ROOT));
    }
}
