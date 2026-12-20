package com.covinoc.wolkvox.tarjeta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Motor de plantillas compatible con lo básico del "Adaptive Cards Templating" de Microsoft:
 * <ul>
 *   <li>{@code ${variable}} o {@code ${a.b}} dentro de cualquier texto;</li>
 *   <li>{@code "$data": "${lista}"} en un objeto: el objeto se repite por cada elemento;</li>
 *   <li>{@code "$when": "${condicion}"} (o {@code "${!condicion}"}): el objeto solo aparece si se cumple;</li>
 *   <li>{@code $root} (datos de la tarjeta), {@code $index} (posición en la repetición).</li>
 * </ul>
 * Las variables se buscan primero en el elemento que se está repitiendo y luego hacia afuera.
 */
public final class MotorPlantillas {

    private static final Pattern EXPRESION = Pattern.compile("\\$\\{([^}]*)}");
    private static final Pattern SOLO_EXPRESION = Pattern.compile("^\\$\\{([^}]*)}$");

    public record Resultado(JsonNode tarjeta, List<String> advertencias) {
    }

    private record Ambito(Object datos, int indice) {
    }

    public Resultado renderizar(JsonNode plantilla, Map<String, Object> datos) {
        Contexto ctx = new Contexto(datos);
        List<JsonNode> salida = ctx.procesar(plantilla);
        JsonNode tarjeta = salida.isEmpty() ? JsonNodeFactory.instance.objectNode() : salida.get(0);
        return new Resultado(tarjeta, List.copyOf(ctx.advertencias));
    }

    private static final class Contexto {
        private final Map<String, Object> raiz;
        private final Deque<Ambito> ambitos = new ArrayDeque<>();
        private final Set<String> advertencias = new LinkedHashSet<>();

        Contexto(Map<String, Object> raiz) {
            this.raiz = raiz;
            ambitos.push(new Ambito(raiz, 0));
        }

        List<JsonNode> procesar(JsonNode nodo) {
            if (nodo.isObject()) {
                return procesarObjetoConDirectivas((ObjectNode) nodo);
            }
            if (nodo.isArray()) {
                ArrayNode lista = JsonNodeFactory.instance.arrayNode();
                nodo.forEach(item -> procesar(item).forEach(lista::add));
                return List.of(lista);
            }
            if (nodo.isTextual()) {
                return List.of(sustituir(nodo.asText()));
            }
            return List.of(nodo.deepCopy());
        }

        private List<JsonNode> procesarObjetoConDirectivas(ObjectNode obj) {
            if (obj.has("$data")) {
                Object valor = valorDe(obj.get("$data"));
                List<?> elementos = valor instanceof List<?> l ? l : valor == null ? List.of() : List.of(valor);
                List<JsonNode> repetidos = new ArrayList<>();
                for (int i = 0; i < elementos.size(); i++) {
                    ambitos.push(new Ambito(elementos.get(i), i));
                    try {
                        if (cumple(obj)) {
                            repetidos.add(procesarCampos(obj));
                        }
                    } finally {
                        ambitos.pop();
                    }
                }
                return repetidos;
            }
            return cumple(obj) ? List.of(procesarCampos(obj)) : List.of();
        }

        private boolean cumple(ObjectNode obj) {
            JsonNode when = obj.get("$when");
            if (when == null) {
                return true;
            }
            if (when.isBoolean()) {
                return when.asBoolean();
            }
            Matcher m = SOLO_EXPRESION.matcher(when.asText().trim());
            return verdadero(m.matches() ? evaluar(m.group(1)) : when.asText());
        }

        private ObjectNode procesarCampos(ObjectNode obj) {
            ObjectNode copia = JsonNodeFactory.instance.objectNode();
            Iterator<Map.Entry<String, JsonNode>> campos = obj.fields();
            while (campos.hasNext()) {
                Map.Entry<String, JsonNode> campo = campos.next();
                if (campo.getKey().equals("$data") || campo.getKey().equals("$when")) {
                    continue;
                }
                List<JsonNode> r = procesar(campo.getValue());
                if (!r.isEmpty()) {
                    copia.set(campo.getKey(), r.get(0));
                }
            }
            return copia;
        }

        private Object valorDe(JsonNode data) {
            if (data.isTextual()) {
                Matcher m = SOLO_EXPRESION.matcher(data.asText().trim());
                if (m.matches()) {
                    return evaluar(m.group(1));
                }
                return data.asText();
            }
            if (data.isArray()) {
                List<Object> lista = new ArrayList<>();
                data.forEach(lista::add);
                return lista;
            }
            return data;
        }

        private JsonNode sustituir(String texto) {
            Matcher solo = SOLO_EXPRESION.matcher(texto);
            if (solo.matches()) {
                Object valor = evaluar(solo.group(1));
                if (valor instanceof Boolean b) {
                    return BooleanNode.valueOf(b);
                }
                if (valor instanceof Number n) {
                    return JsonNodeFactory.instance.numberNode(n.longValue());
                }
                return TextNode.valueOf(aTexto(valor, solo.group(1)));
            }
            Matcher m = EXPRESION.matcher(texto);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                m.appendReplacement(sb, Matcher.quoteReplacement(aTexto(evaluar(m.group(1)), m.group(1))));
            }
            m.appendTail(sb);
            return TextNode.valueOf(sb.toString());
        }

        private Object evaluar(String expresion) {
            String e = expresion.trim();
            if (e.startsWith("!")) {
                return !verdadero(evaluar(e.substring(1)));
            }
            if (e.isEmpty()) {
                return null;
            }
            String[] partes = e.split("\\.");
            Object actual;
            int desde = 1;
            switch (partes[0]) {
                case "$root" -> actual = raiz;
                case "$data" -> actual = ambitos.peek().datos();
                case "$index" -> {
                    return ambitos.peek().indice();
                }
                default -> {
                    actual = buscarEnAmbitos(partes[0]);
                    if (actual == NO_EXISTE) {
                        advertencias.add("La variable ${" + e + "} no existe; se dejó vacía.");
                        return null;
                    }
                }
            }
            for (int i = desde; i < partes.length; i++) {
                if (actual instanceof Map<?, ?> mapa && mapa.containsKey(partes[i])) {
                    actual = mapa.get(partes[i]);
                } else {
                    advertencias.add("La variable ${" + e + "} no existe; se dejó vacía.");
                    return null;
                }
            }
            return actual;
        }

        private static final Object NO_EXISTE = new Object();

        private Object buscarEnAmbitos(String nombre) {
            for (Ambito a : ambitos) {
                if (a.datos() instanceof Map<?, ?> mapa && mapa.containsKey(nombre)) {
                    return mapa.get(nombre);
                }
            }
            return NO_EXISTE;
        }

        private String aTexto(Object valor, String expresion) {
            if (valor == null) {
                return "";
            }
            if (valor instanceof List<?> || valor instanceof Map<?, ?>) {
                advertencias.add("${" + expresion.trim() + "} es una lista; úsala con \"$data\" para repetir un elemento.");
                return "";
            }
            return String.valueOf(valor);
        }

        private static boolean verdadero(Object valor) {
            if (valor == null) {
                return false;
            }
            if (valor instanceof Boolean b) {
                return b;
            }
            if (valor instanceof Number n) {
                return n.doubleValue() != 0;
            }
            if (valor instanceof List<?> l) {
                return !l.isEmpty();
            }
            String s = String.valueOf(valor).trim();
            return !s.isEmpty() && !s.equalsIgnoreCase("false") && !s.equals("0");
        }
    }
}
