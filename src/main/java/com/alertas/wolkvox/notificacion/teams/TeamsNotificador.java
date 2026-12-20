package com.alertas.wolkvox.notificacion.teams;

import com.alertas.wolkvox.error.NotificacionException;
import com.alertas.wolkvox.notificacion.Notificador;
import com.alertas.wolkvox.notificacion.ResumenAlertas;
import com.alertas.wolkvox.util.ErroresRed;
import com.alertas.wolkvox.util.Textos;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** Envía la tarjeta al webhook de Teams (Workflows / Power Automate) de una operación. */
public final class TeamsNotificador implements Notificador {

    private static final Logger LOG = Logger.getLogger(TeamsNotificador.class);

    /** Arma el cuerpo JSON del mensaje para un resumen. */
    @FunctionalInterface
    public interface ConstructorMensaje {
        byte[] construir(ResumenAlertas resumen) throws NotificacionException;
    }

    private final URI webhook;
    private final ConstructorMensaje constructor;
    private final Duration timeout;
    private final HttpClient http;

    public TeamsNotificador(URI webhook, ConstructorMensaje constructor, Duration timeout, HttpClient http) {
        this.webhook = webhook;
        this.constructor = constructor;
        this.timeout = timeout;
        this.http = http;
    }

    @Override
    public String nombre() {
        return "Teams";
    }

    @Override
    public void notificar(ResumenAlertas resumen) throws NotificacionException, InterruptedException {
        enviar(constructor.construir(resumen));
    }

    /** Envía un mensaje ya armado (también se usa para la prueba desde el editor). */
    public void enviar(byte[] cuerpo) throws NotificacionException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(webhook)
                .timeout(timeout)
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofByteArray(cuerpo))
                .build();
        HttpResponse<String> respuesta;
        try {
            respuesta = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new NotificacionException(ErroresRed.describir(e, "Teams", webhook, timeout,
                    "Revisa el enlace de Teams de la operación."), e);
        }
        int status = respuesta.statusCode();
        LOG.infof("Teams respondió HTTP %d", status);
        if (status / 100 != 2) {
            LOG.warnf("Respuesta de Teams: %s", Textos.recortar(respuesta.body(), 1000));
            throw new NotificacionException(mensajeHttp(status, respuesta.body()));
        }
    }

    static String mensajeHttp(int status, String cuerpo) {
        String base = "Teams respondió HTTP " + status;
        return switch (status) {
            case 400 -> base + ": rechazó la tarjeta. Detalle: " + Textos.recortar(cuerpo, 200);
            case 401, 403 -> base + ": el enlace no tiene permiso. Revisa que el flujo de Workflows siga activo.";
            case 404 -> base + ": el enlace no existe (pudo ser eliminado). Crea uno nuevo y actualízalo en la operación.";
            case 429 -> base + ": Teams limitó los envíos; se intentará en el siguiente reporte.";
            default -> status >= 500
                    ? base + ": error interno de Teams/Power Automate; se intentará en el siguiente reporte."
                    : base + ". Detalle: " + Textos.recortar(cuerpo, 200);
        };
    }
}
