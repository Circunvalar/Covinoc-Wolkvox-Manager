package com.covinoc.wolkvox.fuente;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.util.Tiempo;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Convierte la respuesta de "Real time agents" en {@link Agente}.
 * <p>
 * Formato esperado: {"code":200,"error":null,"msg":"...","data":[{...}, ...]}.
 * También se acepta un arreglo directamente en la raíz.
 */
public final class ParserRespuestaWolkvox {

    private static final Logger LOG = Logger.getLogger(ParserRespuestaWolkvox.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String campoTiempoEstado;

    public ParserRespuestaWolkvox(String campoTiempoEstado) {
        this.campoTiempoEstado = campoTiempoEstado;
    }

    public List<Agente> parsear(String cuerpo) throws FuenteDatosException {
        if (cuerpo == null || cuerpo.isBlank()) {
            throw new FuenteDatosException("Wolkvox respondió vacío.");
        }
        JsonNode raiz;
        try {
            raiz = MAPPER.readTree(cuerpo);
        } catch (JsonProcessingException e) {
            throw new FuenteDatosException("La respuesta de Wolkvox no es un JSON válido. Inicio de la respuesta: "
                    + Textos.recortar(cuerpo, 200), e);
        }

        if (raiz.isObject() && raiz.has("code")) {
            int code = raiz.path("code").asInt(200);
            if (code != 200) {
                String msg = primerTexto(raiz, "msg", "error", "message");
                throw new FuenteDatosException("Wolkvox devolvió code=" + code
                        + (msg.isEmpty() ? "" : ": " + msg) + pista(code));
            }
        }

        JsonNode arreglo = raiz.isArray() ? raiz : raiz.path("data");
        if (arreglo.isMissingNode() || arreglo.isNull()) {
            return List.of();
        }
        if (!arreglo.isArray()) {
            throw new FuenteDatosException("La respuesta de Wolkvox no trae la lista de agentes en 'data'. "
                    + "Inicio de la respuesta: " + Textos.recortar(cuerpo, 200));
        }

        List<Agente> agentes = new ArrayList<>();
        int descartados = 0;
        for (JsonNode nodo : arreglo) {
            String id = nodo.path("agent_id").asText("").trim();
            if (!nodo.isObject() || id.isEmpty()) {
                descartados++;
                continue;
            }
            agentes.add(new Agente(
                    id,
                    nodo.path("agent_name").asText("").trim(),
                    nodo.path("agent_status").asText("").trim(),
                    Tiempo.segundosDesdeApi(nodo.get(campoTiempoEstado)),
                    nodo));
        }
        if (descartados > 0) {
            LOG.warnf("Se descartaron %s registros de Wolkvox sin agent_id", descartados);
        }
        return agentes;
    }

    private static String primerTexto(JsonNode raiz, String... campos) {
        for (String campo : campos) {
            JsonNode n = raiz.get(campo);
            if (n != null && !n.isNull() && !n.asText().isBlank()) {
                return n.asText().trim();
            }
        }
        return "";
    }

    private static String pista(int code) {
        return switch (code) {
            case 401, 403 -> ". Revisa el token de Wolkvox de la operación";
            case 429 -> ". Demasiadas consultas: Wolkvox no permite consultas simultáneas con el mismo token";
            default -> "";
        };
    }
}
