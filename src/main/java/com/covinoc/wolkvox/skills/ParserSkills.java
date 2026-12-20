package com.covinoc.wolkvox.skills;

import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * Interpreta respuestas de Wolkvox relacionadas con skills. Es tolerante con el formato porque
 * los endpoints se configuran en app.properties: acepta {"code":200,"data":[...]} o un arreglo en
 * la raíz, y cada elemento puede ser un texto o un objeto.
 */
public final class ParserSkills {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final List<String> camposNombreSkill;
    private final List<String> camposAgente;

    public ParserSkills(List<String> camposNombreSkill, List<String> camposAgente) {
        this.camposNombreSkill = List.copyOf(camposNombreSkill);
        this.camposAgente = List.copyOf(camposAgente);
    }

    /** Nombres de skill de una respuesta "skills de un agente". */
    public List<String> skills(String cuerpo) throws FuenteDatosException {
        List<String> skills = new ArrayList<>();
        for (JsonNode n : elementos(cuerpo)) {
            if (n.isValueNode()) {
                skills.addAll(Textos.separarLista(n.asText()));
            } else if (n.has("skills")) {
                skills.addAll(skillsDeCampo(n.get("skills"), camposNombreSkill));
            } else {
                String nombre = primerCampo(n, camposNombreSkill);
                if (!nombre.isEmpty()) {
                    skills.add(nombre);
                }
            }
        }
        return Textos.separarLista(String.join(",", skills));
    }

    /** IDs de agente de una respuesta "agentes de una skill". */
    public List<String> agentes(String cuerpo) throws FuenteDatosException {
        List<String> ids = new ArrayList<>();
        for (JsonNode n : elementos(cuerpo)) {
            String id = n.isValueNode() ? n.asText().trim() : primerCampo(n, camposAgente);
            if (!id.isEmpty() && !ids.contains(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    /**
     * Skills que vienen en un campo del JSON de tiempo real: puede ser texto "a, b", un arreglo
     * de textos o un arreglo de objetos.
     */
    public static List<String> skillsDeCampo(JsonNode campo, List<String> camposNombre) {
        if (campo == null || campo.isNull() || campo.isMissingNode()) {
            return List.of();
        }
        if (campo.isValueNode()) {
            return Textos.separarLista(campo.asText());
        }
        List<String> lista = new ArrayList<>();
        for (JsonNode n : campo) {
            String nombre = n.isValueNode() ? n.asText() : primerCampo(n, camposNombre);
            lista.addAll(Textos.separarLista(nombre));
        }
        return Textos.separarLista(String.join(",", lista));
    }

    private static Iterable<JsonNode> elementos(String cuerpo) throws FuenteDatosException {
        if (cuerpo == null || cuerpo.isBlank()) {
            throw new FuenteDatosException("Wolkvox respondió vacío a la consulta de skills.");
        }
        JsonNode raiz;
        try {
            raiz = MAPPER.readTree(cuerpo);
        } catch (JsonProcessingException e) {
            throw new FuenteDatosException("La respuesta de skills no es un JSON válido. Inicio: "
                    + Textos.recortar(cuerpo, 200), e);
        }
        if (raiz.isObject() && raiz.has("code") && raiz.path("code").asInt(200) != 200) {
            throw new FuenteDatosException("Wolkvox devolvió code=" + raiz.path("code").asText()
                    + " en la consulta de skills: " + raiz.path("msg").asText(raiz.path("error").asText("")));
        }
        JsonNode datos = raiz.isArray() ? raiz : raiz.path("data");
        if (datos.isMissingNode() || datos.isNull()) {
            return List.of();
        }
        if (!datos.isArray()) {
            return List.of(datos);
        }
        return datos;
    }

    private static String primerCampo(JsonNode n, List<String> campos) {
        for (String campo : campos) {
            JsonNode v = n.get(campo);
            if (v != null && !v.isNull() && !v.asText().isBlank()) {
                return v.asText().trim();
            }
        }
        return "";
    }
}
