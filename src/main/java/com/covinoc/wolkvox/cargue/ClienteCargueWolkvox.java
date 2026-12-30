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
        // Cada registro con todos los campos del esquema, en blanco los que no trae la base
        List<ObjectNode> completos = registros.stream().map(r -> {
            ObjectNode c = json.createObjectNode();
            formato.camposWolkvox().forEach(campo -> c.put(campo, r.path(campo).asText("")));
            r.fields().forEachRemaining(f -> {
                if (!c.has(f.getKey())) {
                    c.set(f.getKey(), f.getValue());
                }
            });
            return c;
        }).toList();
        String cuerpo;
        try {
            cuerpo = json.writeValueAsString(completos);
        } catch (IOException e) {
            return new ResultadoEnvio.Rechazado("No se pudieron preparar los registros.");
        }
        ResultadoEnvio r = enviar("POST", uri(servidor, consulta), token, cuerpo, "total_registers", registros.size());
        LOG.infof("Cargue a la campaña %s: %d registros enviados -> %s", campaignId, registros.size(), resumen(r));
        return r;
    }

    public ResultadoEnvio remarcar(String servidor, String token, String campaignId, String codMachine) {
        ObjectNode cuerpo = json.createObjectNode().put("field", "Cod_Machine").put("value", codMachine);
        ResultadoEnvio r = enviar("PUT", uri(servidor, "campaign.php?api=recall_records&campaign_id=" + campaignId), token,
                cuerpo.toString(), "affected_records", -1);
        LOG.infof("Remarcar %s en la campaña %s -> %s", codMachine, campaignId, resumen(r));
        return r;
    }

    private static String resumen(ResultadoEnvio r) {
        return switch (r) {
            case ResultadoEnvio.Confirmado c -> "confirmado (" + c.registros() + ")";
            case ResultadoEnvio.Rechazado x -> "rechazado: " + x.motivo();
            case ResultadoEnvio.Incierto x -> "incierto: " + x.motivo();
            // Sin el texto de los motivos: pueden traer datos de los registros
            case ResultadoEnvio.DatosRechazados d -> "datos rechazados: aceptó " + d.aceptados() + ", rechazó " + d.rechazados();
        };
    }

    private URI uri(String servidor, String consulta) {
        return destinos.urlWolkvox(config.wolkvox().urlApi() + consulta, servidor);
    }

    private ResultadoEnvio enviar(String metodo, URI uri, String token, String cuerpo, String campoCantidad, int enviados) {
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
        JsonNode raiz = leer(r.body());
        JsonNode datos = datos(raiz);
        // Wolkvox revisó los registros y rechazó algunos (puede llegar con HTTP 404): no se arregla reintentando
        JsonNode errores = datos == null ? null : datos.get("array_errors");
        int conError = entero(datos == null ? null : datos.get("total_errors"));
        if ((errores != null && errores.isArray() && !errores.isEmpty()) || conError > 0) {
            int aceptados = Math.max(0, entero(datos.get("total_success")));
            int rechazados = conError > 0 ? conError : errores.size();
            return new ResultadoEnvio.DatosRechazados(aceptados, rechazados, motivos(errores));
        }
        if (r.statusCode() < 200 || r.statusCode() > 299) {
            return new ResultadoEnvio.Rechazado("Wolkvox respondió HTTP " + r.statusCode() + textoWolkvox(raiz));
        }
        if (raiz == null || !raiz.isObject()) {
            return new ResultadoEnvio.Incierto("Wolkvox respondió algo que no se pudo leer.");
        }
        JsonNode error = raiz.get("error");
        if (error != null && !error.isNull() && !error.asText().isBlank() && !"null".equalsIgnoreCase(error.asText())) {
            return new ResultadoEnvio.Rechazado("Wolkvox respondió: " + Textos.recortar(error.asText(), 200));
        }
        int exitosos = entero(datos == null ? null : datos.get("total_success"));
        if (exitosos >= 0 && enviados >= 0) {
            return new ResultadoEnvio.Confirmado(exitosos);
        }
        JsonNode cantidad = raiz.get(campoCantidad);
        if (cantidad == null && datos != null) {
            cantidad = datos.get(campoCantidad);
        }
        if (cantidad != null && cantidad.asText().trim().matches("\\d+")) {
            return new ResultadoEnvio.Confirmado(Integer.parseInt(cantidad.asText().trim()));
        }
        // El ejemplo oficial de éxito trae total_registers en blanco: vale el mensaje "All records has been added"
        String msg = raiz.path("msg").asText("").toLowerCase(java.util.Locale.ROOT);
        if (enviados >= 0 && msg.contains("all records has been added")) {
            return new ResultadoEnvio.Confirmado(enviados);
        }
        return new ResultadoEnvio.Incierto("Wolkvox no dijo cuántos registros aplicó.");
    }

    private JsonNode leer(String cuerpo) {
        try {
            return json.readTree(cuerpo);
        } catch (IOException e) {
            return null;
        }
    }

    /** El objeto con los totales: data[0], data o la raíz. */
    private static JsonNode datos(JsonNode raiz) {
        if (raiz == null || !raiz.isObject()) {
            return null;
        }
        JsonNode data = raiz.get("data");
        if (data != null && data.isArray() && !data.isEmpty() && data.get(0).isObject()) {
            return data.get(0);
        }
        return data != null && data.isObject() ? data : raiz;
    }

    /** Número de un campo (Wolkvox los manda como texto); -1 si no viene o no es número. */
    private static int entero(JsonNode n) {
        if (n == null || n.isNull()) {
            return -1;
        }
        String t = n.asText().trim();
        return t.matches("\\d{1,9}") ? Integer.parseInt(t) : -1;
    }

    /** " (error: …, msg: …)" con los campos de texto de Wolkvox, sin copiar la respuesta cruda. */
    private static String textoWolkvox(JsonNode raiz) {
        if (raiz == null || !raiz.isObject()) {
            return ".";
        }
        java.util.List<String> partes = new java.util.ArrayList<>();
        for (String campo : List.of("error", "msg")) {
            JsonNode v = raiz.get(campo);
            if (v != null && v.isValueNode() && !v.isNull() && !v.asText().isBlank()) {
                partes.add(Textos.recortar(v.asText(), 120));
            }
        }
        return partes.isEmpty() ? "." : ": " + String.join(", ", partes) + ".";
    }

    private static final java.util.regex.Pattern POSICION =
            java.util.regex.Pattern.compile("(?i),?\\s*object position\\s*\\d+");

    private static final java.util.regex.Pattern CAMPO_MOTIVO =
            java.util.regex.Pattern.compile("(?i).*(error|msg|message|mensaje|motivo|reason|descrip|detail|observ).*");

    /**
     * Motivos de los registros rechazados, agrupados: "Invalid phone (2); Duplicated record (1)". De cada
     * error se toman solo los campos que parecen un mensaje; si no hay, se dice qué campos trae (sin valores).
     */
    static String motivos(JsonNode errores) {
        java.util.Map<String, Integer> conteo = new java.util.LinkedHashMap<>();
        if (errores != null && errores.isArray()) {
            for (JsonNode e : errores) {
                String motivo;
                if (e.isValueNode()) {
                    motivo = e.asText();
                } else if (e.isObject()) {
                    java.util.List<String> textos = new java.util.ArrayList<>();
                    java.util.List<String> campos = new java.util.ArrayList<>();
                    e.fields().forEachRemaining(c -> {
                        campos.add(c.getKey());
                        if (CAMPO_MOTIVO.matcher(c.getKey()).matches() && c.getValue().isValueNode()
                                && !c.getValue().isNull() && !c.getValue().asText().isBlank()) {
                            textos.add(c.getValue().asText());
                        }
                    });
                    motivo = textos.isEmpty() ? "sin motivo (campos: " + String.join(", ", campos) + ")" : String.join("; ", textos);
                } else {
                    motivo = "sin motivo";
                }
                // Wolkvox agrega la posición de cada registro ("…, object position 3"): sin ella se agrupan
                motivo = POSICION.matcher(motivo).replaceAll("");
                conteo.merge(Textos.recortar(motivo.trim(), 150), 1, Integer::sum);
            }
        }
        if (conteo.isEmpty()) {
            return "Wolkvox no dio el motivo.";
        }
        java.util.List<String> partes = new java.util.ArrayList<>();
        conteo.entrySet().stream().limit(5).forEach(m -> partes.add(m.getKey() + " (" + m.getValue() + ")"));
        String texto = String.join("; ", partes);
        return conteo.size() > 5 ? texto + "; y " + (conteo.size() - 5) + " motivo(s) más" : texto;
    }
}
