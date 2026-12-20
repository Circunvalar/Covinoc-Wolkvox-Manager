package com.covinoc.wolkvox.fuente;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.util.ErroresRed;
import com.covinoc.wolkvox.util.Textos;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/** Consume GET real_time.php?api=agents con el header wolkvox-token. */
public final class WolkvoxApiFuente implements FuenteAgentes {

    private static final Logger LOG = Logger.getLogger(WolkvoxApiFuente.class);

    /**
     * Wolkvox no permite consultas simultáneas con el mismo token. Si dos operaciones comparten
     * token, sus consultas se hacen una después de la otra.
     */
    private static final Map<String, ReentrantLock> CANDADOS_POR_TOKEN = new ConcurrentHashMap<>();

    private final URI uri;
    private final String token;
    private final Duration timeout;
    private final ParserRespuestaWolkvox parser;
    private final HttpClient http;

    /** Candado del token: toda consulta a Wolkvox con ese token debe hacerse con él tomado. */
    public static ReentrantLock candado(String token) {
        return CANDADOS_POR_TOKEN.computeIfAbsent(token, t -> new ReentrantLock());
    }

    public WolkvoxApiFuente(URI uri, String token, Duration timeout, ParserRespuestaWolkvox parser, HttpClient http) {
        this.uri = uri;
        this.token = token;
        this.timeout = timeout;
        this.parser = parser;
        this.http = http;
    }

    @Override
    public List<Agente> obtenerAgentes() throws FuenteDatosException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("wolkvox-token", token)
                .header("Accept", "application/json")
                .GET()
                .build();

        ReentrantLock candado = candado(token);
        candado.lockInterruptibly();
        HttpResponse<String> respuesta;
        try {
            LOG.infof("Consultando Wolkvox: %s", uri);
            respuesta = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new FuenteDatosException(ErroresRed.describir(e, "Wolkvox", uri, timeout,
                    "Revisa el servidor de Wolkvox de la operación."), e);
        } finally {
            candado.unlock();
        }

        int status = respuesta.statusCode();
        LOG.infof("Wolkvox respondió HTTP %s (%s caracteres)", status, respuesta.body().length());
        if (status != 200) {
            LOG.warnf("Cuerpo de la respuesta con error: %s", Textos.recortar(respuesta.body(), 1000));
            throw new FuenteDatosException(mensajeHttp(status, respuesta.body()));
        }
        return parser.parsear(respuesta.body());
    }

    @Override
    public String descripcion() {
        return "API Wolkvox (" + uri.getHost() + ")";
    }

    static String mensajeHttp(int status, String cuerpo) {
        String base = "Wolkvox respondió HTTP " + status;
        return switch (status) {
            case 401, 403 -> base + ": el token fue rechazado. Revisa el token de Wolkvox de la operación.";
            case 404 -> base + ": la URL no existe. Revisa el servidor de Wolkvox de la operación.";
            case 429 -> base + ": demasiadas consultas. Wolkvox no permite consultas simultáneas con el mismo token.";
            default -> status >= 500
                    ? base + ": error interno de Wolkvox; se intentará en el siguiente reporte."
                    : base + ". Detalle: " + Textos.recortar(cuerpo, 200);
        };
    }
}
