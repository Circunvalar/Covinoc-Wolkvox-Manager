package com.covinoc.wolkvox.campanas;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.ValidacionException;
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
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Consultas de campañas a Wolkvox con el servidor y el token de la operación:
 * <ul>
 *   <li>information.php?api=campaigns[&campaign=ID]: lista o consulta de campañas;</li>
 *   <li>campaign.php?api=campaign_15&campaign_id=ID: exporte de todos los registros.</li>
 * </ul>
 * Usa el mismo candado por token que las alertas: Wolkvox no admite consultas simultáneas sin límite.
 */
@ApplicationScoped
public class ClienteCampanasWolkvox {

    private static final Logger LOG = Logger.getLogger(ClienteCampanasWolkvox.class);

    @Inject
    ConfigAlertas config;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    ObjectMapper json;

    /** Valida que el ID de campaña sea solo números (es lo que usa Wolkvox). */
    public static String validarId(String campaignId) {
        String id = campaignId == null ? "" : campaignId.trim();
        if (!id.matches("[0-9]{1,15}")) {
            throw new ValidacionException("El ID de la campaña debe ser el número que tiene en Wolkvox (solo dígitos).");
        }
        return id;
    }

    public List<CampanaWolkvox> listar(String servidor, String token) throws FuenteDatosException, InterruptedException {
        return parsear(texto(uri(servidor, "information.php?api=campaigns"), token, "la lista de campañas"));
    }

    public Optional<CampanaWolkvox> consultar(String servidor, String token, String campaignId)
            throws FuenteDatosException, InterruptedException {
        String id = validarId(campaignId);
        return parsear(texto(uri(servidor, "information.php?api=campaigns&campaign=" + id), token, "la campaña " + id))
                .stream().filter(c -> id.equals(c.campaignId())).findFirst();
    }

    /** Códigos de actividad de la operación con su descripción y grupo (information.php?api=activity_codes). */
    public com.covinoc.wolkvox.exportes.CodigosActividad codigosActividad(String servidor, String token)
            throws FuenteDatosException, InterruptedException {
        String cuerpo = texto(uri(servidor, "information.php?api=activity_codes"), token, "los códigos de actividad");
        JsonNode raiz;
        try {
            raiz = json.readTree(cuerpo);
        } catch (IOException e) {
            throw new FuenteDatosException("Wolkvox respondió algo que no es la lista de códigos de actividad.", e);
        }
        JsonNode datos = raiz == null ? null : raiz.get("data");
        if (datos == null || !datos.isArray()) {
            throw new FuenteDatosException("Wolkvox no devolvió códigos de actividad"
                    + (raiz != null && raiz.hasNonNull("msg") ? ": " + Textos.recortar(raiz.get("msg").asText(), 200) : "."));
        }
        List<String[]> filas = new ArrayList<>();
        for (JsonNode c : datos) {
            String codigo = texto(c, "cod_act");
            filas.add(new String[]{codigo.isEmpty() ? texto(c, "code_act") : codigo, texto(c, "description_cod_act"), texto(c, "type_code")});
        }
        com.covinoc.wolkvox.exportes.CodigosActividad codigos = com.covinoc.wolkvox.exportes.CodigosActividad.de(filas);
        LOG.infof("Códigos de actividad de Wolkvox: %d (grupo 1: %d, grupo 2: %d)", codigos.tamano(),
                codigos.grupo1().size(), codigos.grupo2().size());
        return codigos;
    }

    /** Descarga el exporte de la campaña al archivo indicado (sin cargarlo en memoria). */
    public void descargarExporte(String servidor, String token, String campaignId, Path destino)
            throws FuenteDatosException, InterruptedException {
        String id = validarId(campaignId);
        URI uri = uri(servidor, "campaign.php?api=campaign_15&campaign_id=" + id);
        long inicio = System.nanoTime();
        HttpResponse<Path> r = enviar(uri, token, HttpResponse.BodyHandlers.ofFile(destino), "el exporte de la campaña " + id);
        long bytes;
        try {
            bytes = Files.size(destino);
        } catch (IOException e) {
            bytes = -1;
        }
        LOG.infof("Exporte de la campaña %s: Wolkvox respondió HTTP %d en %.1f s, %d bytes, tipo %s", id, r.statusCode(),
                (System.nanoTime() - inicio) / 1e9, bytes, r.headers().firstValue("Content-Type").orElse("(sin tipo)"));
        if (r.statusCode() != 200) {
            String cuerpo;
            try {
                cuerpo = Files.readString(destino, StandardCharsets.UTF_8);
            } catch (IOException e) {
                cuerpo = "";
            }
            throw error(r.statusCode(), cuerpo);
        }
    }

    private URI uri(String servidor, String consulta) {
        return destinos.urlWolkvox(config.wolkvox().urlApi() + consulta, servidor);
    }

    private String texto(URI uri, String token, String que) throws FuenteDatosException, InterruptedException {
        HttpResponse<String> r = enviar(uri, token, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8), que);
        if (r.statusCode() != 200) {
            throw error(r.statusCode(), r.body());
        }
        return r.body();
    }

    private <T> HttpResponse<T> enviar(URI uri, String token, HttpResponse.BodyHandler<T> manejador, String que)
            throws FuenteDatosException, InterruptedException {
        Duration timeout = Duration.ofSeconds(config.wolkvox().timeoutSegundos());
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("wolkvox-token", token)
                .header("Accept", "application/json")
                .GET()
                .build();
        ReentrantLock candado = WolkvoxApiFuente.candado(token);
        candado.lockInterruptibly();
        try {
            LOG.infof("Consultando %s en Wolkvox: %s", que, uri);
            return conector.http().send(request, manejador);
        } catch (IOException e) {
            LOG.warnf("No se pudo consultar %s en Wolkvox (%s): %s: %s", que, uri, e.getClass().getName(), e.getMessage());
            throw new FuenteDatosException(ErroresRed.describir(e, "Wolkvox", uri, timeout,
                    "Revisa el servidor de Wolkvox de la operación."), e);
        } finally {
            candado.unlock();
        }
    }

    private static FuenteDatosException error(int status, String cuerpo) {
        LOG.warnf("Wolkvox respondió HTTP %d: %s", status, Textos.recortar(cuerpo, 500));
        return new FuenteDatosException(switch (status) {
            case 401, 403 -> "Wolkvox rechazó el token de la operación (HTTP " + status + "). Revisa el token.";
            case 404 -> "Wolkvox respondió que la dirección no existe (HTTP 404). Revisa el servidor de la operación.";
            case 429 -> "Wolkvox pidió esperar: hay demasiadas consultas con este token. Inténtalo en unos minutos.";
            default -> status >= 500 ? "Wolkvox tuvo un error interno (HTTP " + status + "). Inténtalo en unos minutos."
                    : "Wolkvox respondió HTTP " + status + ".";
        });
    }

    List<CampanaWolkvox> parsear(String cuerpo) throws FuenteDatosException {
        JsonNode raiz;
        try {
            raiz = json.readTree(cuerpo);
        } catch (IOException e) {
            throw new FuenteDatosException("Wolkvox respondió algo que no es una lista de campañas.", e);
        }
        JsonNode datos = raiz == null ? null : raiz.get("data");
        List<CampanaWolkvox> campanas = new ArrayList<>();
        if (datos == null || !datos.isArray()) {
            return campanas; // Wolkvox responde sin "data" cuando no hay resultados
        }
        for (JsonNode c : datos) {
            String id = texto(c, "campaign_id");
            if (!id.isEmpty()) {
                campanas.add(new CampanaWolkvox(id, texto(c, "campaign_name"), texto(c, "type_campaign"),
                        texto(c, "status"), texto(c, "records"), texto(c, "skill_id"), texto(c, "last_use")));
            }
        }
        return campanas;
    }

    private static String texto(JsonNode nodo, String campo) {
        JsonNode v = nodo.get(campo);
        return v == null || v.isNull() ? "" : v.asText().trim();
    }
}
