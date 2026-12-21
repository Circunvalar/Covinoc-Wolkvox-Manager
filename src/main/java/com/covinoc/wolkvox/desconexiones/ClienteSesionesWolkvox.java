package com.covinoc.wolkvox.desconexiones;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.fuente.WolkvoxApiFuente;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.util.ErroresRed;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Reporte Login - Logout de Wolkvox (reports_manager.php?api=agent_7): los agentes que iniciaron
 * sesión hoy, con su hora de entrada y de salida. Es la planta del día para las desconexiones.
 */
@ApplicationScoped
public class ClienteSesionesWolkvox {

    private static final Logger LOG = Logger.getLogger(ClienteSesionesWolkvox.class);
    /** Formato de login y logout en la respuesta: "2026-12-21 06:58:04". */
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Inject
    ConfigAlertas config;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    ObjectMapper json;

    /** Los agentes que iniciaron sesión el día indicado, hasta la hora indicada. */
    public List<SesionDia> delDia(String servidor, String token, LocalDate dia, LocalDateTime hasta)
            throws FuenteDatosException, InterruptedException {
        DateTimeFormatter formato = DateTimeFormatter.ofPattern(config.wolkvox().formatoFechaReportes());
        String consulta = "reports_manager.php?api=agent_7&date_ini=" + fecha(dia.atStartOfDay(), formato)
                + "&date_end=" + fecha(hasta, formato);
        URI uri = destinos.urlWolkvox(config.wolkvox().urlApi() + consulta, servidor);
        Duration timeout = Duration.ofSeconds(config.wolkvox().timeoutSegundos());
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout)
                .header("wolkvox-token", token).header("Accept", "application/json").GET().build();
        HttpResponse<String> r;
        ReentrantLock candado = WolkvoxApiFuente.candado(token);
        candado.lockInterruptibly();
        try {
            LOG.infof("Consultando Login - Logout en Wolkvox: %s", uri);
            r = conector.http().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOG.warnf("No se pudo consultar Login - Logout en Wolkvox (%s): %s: %s", uri, e.getClass().getName(), e.getMessage());
            throw new FuenteDatosException(ErroresRed.describir(e, "Wolkvox", uri, timeout,
                    "Revisa el servidor de Wolkvox de la operación."), e);
        } finally {
            candado.unlock();
        }
        if (r.statusCode() != 200) {
            LOG.warnf("Login - Logout: Wolkvox respondió HTTP %d: %s", r.statusCode(), Textos.recortar(r.body(), 500));
            throw new FuenteDatosException("Wolkvox no entregó el reporte Login - Logout (HTTP " + r.statusCode() + ").");
        }
        return parsear(r.body());
    }

    private static String fecha(LocalDateTime t, DateTimeFormatter formato) {
        return URLEncoder.encode(formato.format(t), StandardCharsets.UTF_8).replace("+", "%20");
    }

    List<SesionDia> parsear(String cuerpo) throws FuenteDatosException {
        JsonNode raiz;
        try {
            raiz = json.readTree(cuerpo);
        } catch (IOException e) {
            LOG.warnf("Login - Logout: la respuesta no es JSON. Inicio: %s", Textos.recortar(cuerpo, 300));
            throw new FuenteDatosException("Wolkvox respondió algo que no es el reporte Login - Logout.", e);
        }
        JsonNode datos = raiz == null ? null : raiz.get("data");
        List<SesionDia> sesiones = new ArrayList<>();
        if (datos == null || !datos.isArray()) {
            // Sin "data": nadie ha iniciado sesión, o Wolkvox respondió un error (code y msg al log)
            LOG.infof("Login - Logout sin lista de agentes: code=%s msg=%s", texto(raiz, "code"), texto(raiz, "msg"));
            return sesiones;
        }
        int descartadas = 0;
        for (JsonNode f : datos) {
            String id = texto(f, "agent_id");
            LocalDateTime login = hora(texto(f, "login"));
            LocalDateTime logout = hora(texto(f, "logout"));
            if (id.isEmpty() || logout == null) {
                descartadas++;
                continue;
            }
            sesiones.add(new SesionDia(id, texto(f, "agent_name"), texto(f, "agent_dni"), login, logout));
        }
        if (descartadas > 0) {
            LOG.warnf("Login - Logout: %d fila(s) sin agent_id o sin logout se ignoraron", descartadas);
        }
        return sesiones;
    }

    private static LocalDateTime hora(String texto) {
        if (texto.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(texto, HORA);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String texto(JsonNode nodo, String campo) {
        JsonNode v = nodo == null ? null : nodo.get(campo);
        return v == null || v.isNull() ? "" : v.asText().trim();
    }
}
