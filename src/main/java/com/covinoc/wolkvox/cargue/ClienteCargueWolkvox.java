package com.covinoc.wolkvox.cargue;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.fuente.WolkvoxApiFuente;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Escrituras en Wolkvox para el cargue de listas:
 * <ul>
 *   <li>campaign.php?api=add_record: insertar registros (máx. 10.000 por envío);</li>
 *   <li>campaign.php?api=recall_records: remarcar por resultado de máquina (solo predictivas).</li>
 * </ul>
 * Los logs llevan campaña y cantidades; nunca el contenido de los registros ni el token.
 */
@ApplicationScoped
public class ClienteCargueWolkvox {

    private static final Logger LOG = Logger.getLogger(ClienteCargueWolkvox.class);

    @Inject
    ConfigAlertas config;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    ObjectMapper json;

    private volatile Duration timeoutPrueba;

    /** Solo para pruebas: otro tiempo de espera (null = el de la configuración). */
    void usarTimeout(Duration timeout) {
        this.timeoutPrueba = timeout;
    }

    public ResultadoEnvio agregar(String servidor, String token, FormatoBase formato, String campaignId, List<ObjectNode> registros) {
        String consulta = "campaign.php?api=add_record&type_campaign=" + (formato == FormatoBase.PREVIEW ? "preview" : "predictive")
                + "&campaign_id=" + campaignId + (formato == FormatoBase.PREDICTIVA ? "&campaign_status=stop" : "");
        String cuerpo;
        try {
            cuerpo = json.writeValueAsString(registros);
        } catch (IOException e) {
            return new ResultadoEnvio.Rechazado("No se pudieron preparar los registros.");
        }
        ResultadoEnvio r = enviar("POST", uri(servidor, consulta), token, cuerpo, "total_registers");
        LOG.infof("Cargue a la campaña %s: %d registros enviados -> %s", campaignId, registros.size(), resumen(r));
        return r;
    }

    public ResultadoEnvio remarcar(String servidor, String token, String campaignId, String codMachine) {
        ObjectNode cuerpo = json.createObjectNode().put("field", "Cod_Machine").put("value", codMachine);
        ResultadoEnvio r = enviar("PUT", uri(servidor, "campaign.php?api=recall_records&campaign_id=" + campaignId), token,
                cuerpo.toString(), "affected_records");
        LOG.infof("Remarcar %s en la campaña %s -> %s", codMachine, campaignId, resumen(r));
        return r;
    }

    private static String resumen(ResultadoEnvio r) {
        return switch (r) {
            case ResultadoEnvio.Confirmado c -> "confirmado (" + c.registros() + ")";
            case ResultadoEnvio.Rechazado x -> "rechazado: " + x.motivo();
            case ResultadoEnvio.Incierto x -> "incierto: " + x.motivo();
        };
    }

    private URI uri(String servidor, String consulta) {
        return destinos.urlWolkvox(config.wolkvox().urlApi() + consulta, servidor);
    }

    private ResultadoEnvio enviar(String metodo, URI uri, String token, String cuerpo, String campoCantidad) {
        Duration timeout = timeoutPrueba != null ? timeoutPrueba : Duration.ofSeconds(config.wolkvox().timeoutSegundos());
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("wolkvox-token", token)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .method(metodo, HttpRequest.BodyPublishers.ofString(cuerpo, StandardCharsets.UTF_8))
                .build();
        ReentrantLock candado = WolkvoxApiFuente.candado(token);
        HttpResponse<String> r;
        try {
            candado.lockInterruptibly();
            try {
                r = conector.http().send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            } finally {
                candado.unlock();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ResultadoEnvio.Incierto("Se interrumpió el envío.");
        } catch (ConnectException e) {
            // No se llegó a conectar: Wolkvox no recibió nada, se puede reintentar
            return new ResultadoEnvio.Rechazado("No se pudo conectar con Wolkvox.");
        } catch (IOException e) {
            LOG.warnf("Envío a Wolkvox sin respuesta (%s): %s", uri.getPath(), e.getClass().getSimpleName());
            return new ResultadoEnvio.Incierto("Wolkvox no respondió a tiempo o se cortó la conexión ("
                    + e.getClass().getSimpleName() + ").");
        }
        if (r.statusCode() != 200) {
            return new ResultadoEnvio.Rechazado("Wolkvox respondió HTTP " + r.statusCode() + ": " + Textos.recortar(r.body(), 200));
        }
        JsonNode raiz;
        try {
            raiz = json.readTree(r.body());
        } catch (IOException e) {
            return new ResultadoEnvio.Incierto("Wolkvox respondió algo que no se pudo leer.");
        }
        if (raiz == null || !raiz.isObject()) {
            return new ResultadoEnvio.Incierto("Wolkvox respondió algo que no se pudo leer.");
        }
        JsonNode error = raiz.get("error");
        if (error != null && !error.isNull() && !error.asText().isBlank() && !"null".equalsIgnoreCase(error.asText())) {
            return new ResultadoEnvio.Rechazado("Wolkvox respondió: " + Textos.recortar(error.asText(), 200));
        }
        JsonNode cantidad = raiz.get(campoCantidad);
        if (cantidad == null && raiz.get("data") != null) {
            JsonNode data = raiz.get("data");
            cantidad = data.isArray() && !data.isEmpty() ? data.get(0).get(campoCantidad) : data.get(campoCantidad);
        }
        if (cantidad == null || !cantidad.asText().trim().matches("\\d+")) {
            return new ResultadoEnvio.Incierto("Wolkvox no dijo cuántos registros aplicó.");
        }
        return new ResultadoEnvio.Confirmado(Integer.parseInt(cantidad.asText().trim()));
    }
}
