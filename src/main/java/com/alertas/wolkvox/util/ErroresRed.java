package com.alertas.wolkvox.util;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.time.Duration;

/** Traduce errores de red de {@link java.net.http.HttpClient} a mensajes entendibles. */
public final class ErroresRed {

    private ErroresRed() {
    }

    /**
     * @param servicio      nombre para el mensaje, ej. "Wolkvox"
     * @param pistaServidor qué revisar si el servidor no existe, ej. "Revisa el servidor de Wolkvox de la operación."
     */
    public static String describir(IOException e, String servicio, URI uri, Duration timeout, String pistaServidor) {
        String host = uri.getHost();
        if (e instanceof HttpConnectTimeoutException) {
            return "No se pudo conectar con " + host + " (tiempo de conexión agotado). "
                    + "Revisa tu conexión a internet, VPN o proxy.";
        }
        if (e instanceof HttpTimeoutException) {
            return servicio + " no respondió en " + timeout.toSeconds() + " segundos.";
        }
        if (tieneCausa(e, UnresolvedAddressException.class) || tieneCausa(e, UnknownHostException.class)) {
            return "No se encontró el servidor " + host + ". " + pistaServidor + " También revisa tu conexión a internet.";
        }
        if (tieneCausa(e, ConnectException.class)) {
            return "No se pudo conectar con " + host + ". Revisa tu conexión a internet, VPN o proxy.";
        }
        if (tieneCausa(e, SSLException.class)) {
            return "Error de seguridad (SSL) al conectar con " + host + ": " + e.getMessage();
        }
        return "Error de red con " + servicio + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
    }

    private static boolean tieneCausa(Throwable t, Class<? extends Throwable> tipo) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (tipo.isInstance(c)) {
                return true;
            }
        }
        return false;
    }
}
