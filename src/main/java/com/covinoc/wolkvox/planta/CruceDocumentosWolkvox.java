package com.covinoc.wolkvox.planta;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.fuente.WolkvoxApiFuente;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.util.ErroresRed;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Cruce documento → extensión de Wolkvox para las divisiones cuya tabla no trae la extensión
 * (ACTIVITY y SEP). Consulta la API de agentes de Wolkvox con el token de la campaña y guarda el
 * resultado en memoria unos minutos para no consultarla en cada reporte.
 */
@ApplicationScoped
public class CruceDocumentosWolkvox {

    private static final Logger LOG = Logger.getLogger(CruceDocumentosWolkvox.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Inject
    ConfigAlertas config;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    Clock reloj;

    /**
     * @param porDocumento documento (solo dígitos) → ID de agente en Wolkvox
     * @param campos       campos que trajo la respuesta (para revisar la configuración)
     */
    public record Cruce(Map<String, String> porDocumento, int agentesWolkvox, Set<String> campos, Instant consultado) {
    }

    private final Map<String, Cruce> cache = new ConcurrentHashMap<>();

    public boolean configurado() {
        return config.wolkvox().urlInfoAgentes().filter(s -> !s.isBlank()).isPresent();
    }

    /** Cruce del servidor/token de una campaña (usa la copia en memoria si está vigente). */
    public Cruce cruce(String servidor, String token, boolean forzar) throws FuenteDatosException, InterruptedException {
        String clave = servidor + "|" + Integer.toHexString(token.hashCode());
        Cruce guardado = cache.get(clave);
        Duration vigencia = Duration.ofMinutes(Math.max(1, config.wolkvox().minutosCacheCruce()));
        if (!forzar && guardado != null && guardado.consultado().plus(vigencia).isAfter(reloj.instant())) {
            return guardado;
        }
        Cruce nuevo = consultar(servidor, token);
        cache.put(clave, nuevo);
        return nuevo;
    }

    private Cruce consultar(String servidor, String token) throws FuenteDatosException, InterruptedException {
        String plantilla = config.wolkvox().urlInfoAgentes().filter(s -> !s.isBlank())
                .orElseThrow(() -> new FuenteDatosException("Falta configurar ALERTAS_WOLKVOX_URL_INFO_AGENTES en el .env "
                        + "(API de Wolkvox que lista los agentes con su documento)."));
        URI uri = destinos.urlWolkvox(plantilla, servidor);
        Duration timeout = Duration.ofSeconds(config.wolkvox().timeoutSegundos());
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(timeout)
                .header("wolkvox-token", token).header("Accept", "application/json").GET().build();
        ReentrantLock candado = WolkvoxApiFuente.candado(token);
        candado.lockInterruptibly();
        HttpResponse<String> respuesta;
        try {
            respuesta = conector.http().send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new FuenteDatosException(ErroresRed.describir(e, "Wolkvox", uri, timeout,
                    "Revisa el servidor de Wolkvox de la operación."), e);
        } finally {
            candado.unlock();
        }
        if (respuesta.statusCode() != 200) {
            LOG.warnf("Información de agentes: Wolkvox respondió HTTP %d: %s", respuesta.statusCode(),
                    Textos.recortar(respuesta.body(), 500));
            throw new FuenteDatosException("Wolkvox respondió HTTP " + respuesta.statusCode()
                    + " a la consulta de información de agentes. Revisa ALERTAS_WOLKVOX_URL_INFO_AGENTES y el token.");
        }
        Cruce c = leer(respuesta.body(), config.wolkvox().camposDocumentoAgente(), config.wolkvox().camposIdAgente(),
                reloj.instant());
        LOG.infof("Cruce por documento con Wolkvox (%s): %d agente(s), %d con documento", servidor,
                c.agentesWolkvox(), c.porDocumento().size());
        return c;
    }

    /** Lee la respuesta: un arreglo de agentes, o un objeto con el arreglo en "data". */
    static Cruce leer(String cuerpo, List<String> camposDocumento, List<String> camposId, Instant momento)
            throws FuenteDatosException {
        JsonNode raiz;
        try {
            raiz = MAPPER.readTree(cuerpo == null ? "" : cuerpo);
        } catch (JsonProcessingException e) {
            throw new FuenteDatosException("La respuesta de información de agentes no es un JSON válido.", e);
        }
        if (raiz == null || raiz.isMissingNode()) {
            throw new FuenteDatosException("Wolkvox respondió vacío a la consulta de información de agentes.");
        }
        if (raiz.isObject() && raiz.has("code") && raiz.path("code").asInt(200) != 200) {
            throw new FuenteDatosException("Wolkvox devolvió code=" + raiz.path("code").asText()
                    + " en la consulta de información de agentes: " + raiz.path("msg").asText(raiz.path("error").asText("")));
        }
        JsonNode lista = raiz.isArray() ? raiz : raiz.path("data");
        if (!lista.isArray()) {
            throw new FuenteDatosException("La respuesta de información de agentes no trae una lista de agentes (campo data).");
        }
        Map<String, String> porDocumento = new HashMap<>();
        Set<String> habilitados = new HashSet<>();
        Set<String> campos = new TreeSet<>();
        for (JsonNode n : lista) {
            n.fieldNames().forEachRemaining(campos::add);
            String documento = normalizarDocumento(primerCampo(n, camposDocumento));
            String id = primerCampo(n, camposId);
            if (documento.isEmpty() || id.isEmpty()) {
                continue;
            }
            // Si un documento tiene varios usuarios en Wolkvox, gana el habilitado (campo "enabled")
            boolean habilitado = habilitado(n.path("enabled").asText(""));
            if (!porDocumento.containsKey(documento) || (habilitado && !habilitados.contains(documento))) {
                porDocumento.put(documento, id);
                if (habilitado) {
                    habilitados.add(documento);
                }
            }
        }
        return new Cruce(Map.copyOf(porDocumento), lista.size(), Set.copyOf(campos), momento);
    }

    private static boolean habilitado(String valor) {
        String v = valor.trim().toLowerCase(java.util.Locale.ROOT);
        return !(v.equals("0") || v.equals("false") || v.equals("no") || v.equals("n") || v.equals("inactive"));
    }

    /** Solo los dígitos del documento (la base lo guarda como número; Wolkvox puede traer puntos o espacios). */
    public static String normalizarDocumento(String documento) {
        if (documento == null) {
            return "";
        }
        String digitos = documento.replaceAll("\\D", "");
        return digitos.replaceFirst("^0+(?=.)", "");
    }

    private static String primerCampo(JsonNode n, List<String> campos) {
        for (String campo : campos) {
            JsonNode v = n.get(campo.trim());
            if (v != null && !v.isNull() && !v.asText().isBlank()) {
                return v.asText().trim();
            }
        }
        return "";
    }
}
