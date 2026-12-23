package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Cuenta el avance de una campaña preview leyendo su exporte (campaign_15) por partes, sin
 * cargarlo entero en memoria ni guardar datos de clientes: solo se miran el agente, el código de
 * gestión y el resultado de cada registro.
 * <ul>
 *   <li>Gestionado: tiene código de gestión (o resultado) distinto de "CLEAN".</li>
 *   <li>Pendiente: sin código, o en "CLEAN".</li>
 * </ul>
 */
public final class ConteoAvance {

    private static final Logger LOG = Logger.getLogger(ConteoAvance.class);
    private static final JsonFactory FABRICA = new JsonFactory();

    /** Nombres con que llega cada dato (servidor real y documentación oficial). */
    private static final Set<String> CAMPOS_AGENTE = Set.of("agent_id", "id_agent", "agente");
    private static final Set<String> CAMPOS_CODIGO = Set.of("cod_act", "cod_rslt1", "cod01");
    private static final Set<String> CAMPOS_RESULTADO = Set.of("result", "resultado", "resultadoreg");

    private ConteoAvance() {
    }

    /** Sin código o en CLEAN: aún no se gestiona. */
    static boolean conGestion(String valor) {
        return valor != null && !valor.isBlank() && !valor.trim().equalsIgnoreCase("CLEAN");
    }

    public static ConteoCampana contar(String campaignId, String nombre, ModoAvance modo, Path json)
            throws FuenteDatosException, IOException {
        Map<String, Integer> cargados = new HashMap<>();
        Map<String, Integer> gestionados = new HashMap<>();
        int total = 0;
        int totalGestionados = 0;
        int cleanConAgente = 0;
        boolean conLista = false;
        try (JsonParser p = FABRICA.createParser(json.toFile())) {
            if (p.nextToken() != JsonToken.START_OBJECT) {
                throw new FuenteDatosException("Wolkvox no respondió con los registros de la campaña " + campaignId + ".");
            }
            while (p.nextToken() == JsonToken.FIELD_NAME) {
                String campo = p.currentName();
                JsonToken valor = p.nextToken();
                if (conLista || !(campo.equals("data") || campo.equals("records")) || valor != JsonToken.START_ARRAY) {
                    p.skipChildren();
                    continue;
                }
                conLista = true;
                while (p.nextToken() == JsonToken.START_OBJECT) {
                    String agente = null;
                    String codigo = null;
                    String resultado = null;
                    while (p.nextToken() == JsonToken.FIELD_NAME) {
                        String nombreCampo = p.currentName().toLowerCase(Locale.ROOT);
                        JsonToken t = p.nextToken();
                        if (t == JsonToken.START_OBJECT || t == JsonToken.START_ARRAY) {
                            p.skipChildren();
                            continue;
                        }
                        String texto = t == JsonToken.VALUE_NULL ? null : p.getText();
                        if (CAMPOS_AGENTE.contains(nombreCampo) && agente == null) {
                            agente = texto;
                        } else if (CAMPOS_CODIGO.contains(nombreCampo) && codigo == null) {
                            codigo = texto;
                        } else if (CAMPOS_RESULTADO.contains(nombreCampo) && resultado == null) {
                            resultado = texto;
                        }
                    }
                    total++;
                    String id = Textos.vacio(agente) ? null : agente.trim();
                    boolean gestionado = conGestion(codigo) || conGestion(resultado);
                    if (id != null) {
                        cargados.merge(id, 1, Integer::sum);
                    }
                    if (gestionado) {
                        totalGestionados++;
                        gestionados.merge(id == null ? "" : id, 1, Integer::sum);
                    } else if (id != null) {
                        cleanConAgente++;
                    }
                }
            }
        } catch (JsonProcessingException e) {
            throw new FuenteDatosException("Wolkvox respondió algo que no son los registros de la campaña " + campaignId
                    + ". Inténtalo de nuevo en unos minutos.", e);
        }
        if (!conLista) {
            throw new FuenteDatosException("Wolkvox no entregó los registros de la campaña " + campaignId + ".");
        }
        boolean asignada = switch (modo) {
            case ASIGNADA -> true;
            case FREE -> false;
            case DETECTAR -> cleanConAgente > 0;
        };
        // Solo cifras, nunca datos de clientes
        LOG.infof("Avance campaña %s: %d registros, %d gestionados, %d pendientes con agente, %d agentes; tratada como %s%s",
                campaignId, total, totalGestionados, cleanConAgente, cargados.size(), asignada ? "asignada" : "free",
                modo == ModoAvance.DETECTAR ? " (detectado)" : "");
        return new ConteoCampana(campaignId, nombre, asignada, modo == ModoAvance.DETECTAR, total, totalGestionados,
                new TreeMap<>(cargados), new TreeMap<>(gestionados));
    }
}
