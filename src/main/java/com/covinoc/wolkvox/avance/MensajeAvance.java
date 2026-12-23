package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.avance.PlantillaAvance.Bloque;
import com.covinoc.wolkvox.avance.PlantillaAvance.Campo;
import com.covinoc.wolkvox.avance.PlantillaAvance.Colores;
import com.covinoc.wolkvox.avance.PlantillaAvance.Columna;
import com.covinoc.wolkvox.avance.PlantillaAvance.Envio;
import com.covinoc.wolkvox.avance.PlantillaAvance.TipoBloque;
import com.covinoc.wolkvox.tarjeta.MotorPlantillas;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Arma los mensajes de Teams del avance preview con la plantilla de la operación.
 * <p>
 * El modo visual se convierte en una plantilla de Adaptive Card (con ${...}, $data y $when), así
 * que los dos modos pasan por el mismo motor que la tarjeta de las alertas. Si un mensaje no cabe
 * en Teams (~28 KB), las tablas de asesores se reparten en varios ("parte 1 de 3"...).
 * Los coordinadores con correo en la planta se etiquetan siempre (&lt;at&gt;Nombre&lt;/at&gt;).
 */
public final class MensajeAvance {

    static final int LIMITE_BYTES = 24_000;
    private static final JsonNodeFactory J = JsonNodeFactory.instance;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final MotorPlantillas MOTOR = new MotorPlantillas();
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern MENCION = Pattern.compile("<at>(.*?)</at>");

    private MensajeAvance() {
    }

    /** Mensajes listos para enviar (en orden), las tarjetas (para la vista previa) y lo que hay que revisar. */
    public record Resultado(List<byte[]> mensajes, List<JsonNode> tarjetas, List<String> advertencias) {
    }

    public static Resultado armar(InformeAvance informe, PlantillaAvance plantilla) {
        PlantillaAvance p = plantilla.normalizada();
        JsonNode molde = molde(p);
        List<byte[]> mensajes = new ArrayList<>();
        List<JsonNode> tarjetas = new ArrayList<>();
        Set<String> advertencias = new LinkedHashSet<>();
        if (p.envio() == Envio.POR_COORDINADOR) {
            for (InformeAvance.FilaCoordinador c : informe.coordinadores()) {
                if (!elegido(p, c.coordinador())) {
                    continue;
                }
                Datos d = datos(informe, p, c.coordinador());
                if (d.asesores().isEmpty() && d.free().isEmpty()) {
                    continue;
                }
                partir(molde, d, mensajes, tarjetas, advertencias);
            }
        } else {
            Datos d = datos(informe, p, null);
            if (!d.asesores().isEmpty() || !d.free().isEmpty() || !d.campanas().isEmpty()) {
                partir(molde, d, mensajes, tarjetas, advertencias);
            }
        }
        if (mensajes.isEmpty()) {
            advertencias.add("Con los coordinadores y filtros elegidos no queda nada para enviar.");
        }
        return new Resultado(mensajes, tarjetas, List.copyOf(advertencias));
    }

    /** Plantilla que se usa: la del JSON avanzado o la generada desde el modo visual. */
    public static JsonNode molde(PlantillaAvance p) {
        return p.modo() == Modo.AVANZADO ? leerJson(p.jsonAvanzado()) : generarVisual(p);
    }

    static JsonNode leerJson(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("Escribe el JSON del mensaje o vuelve al modo visual.");
        }
        JsonNode nodo;
        try {
            nodo = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            String donde = e.getLocation() == null ? ""
                    : " (línea " + e.getLocation().getLineNr() + ", columna " + e.getLocation().getColumnNr() + ")";
            throw new IllegalArgumentException("El JSON tiene un error" + donde + ": " + e.getOriginalMessage());
        }
        if (!nodo.isObject() || !"AdaptiveCard".equals(nodo.path("type").asText())) {
            throw new IllegalArgumentException("El JSON debe ser una Adaptive Card: un objeto con \"type\": \"AdaptiveCard\".");
        }
        return nodo;
    }

    // ------------------------------------------------------------------ datos

    /** Filas de cada tabla, ya filtradas, ordenadas y con su color. */
    private record Datos(Map<String, Object> raiz, List<Map<String, Object>> campanas,
                         List<Map<String, Object>> asesores, List<Map<String, Object>> free,
                         List<Map<String, Object>> coordinadores, Map<String, String> menciones) {
    }

    private static boolean elegido(PlantillaAvance p, String coordinador) {
        return p.coordinadores().isEmpty() || p.coordinadores().stream()
                .anyMatch(c -> Textos.normalizar(c).equals(Textos.normalizar(coordinador)));
    }

    private static Datos datos(InformeAvance informe, PlantillaAvance p, String soloCoordinador) {
        Predicate<String> deCoordinador = c -> soloCoordinador == null
                ? elegido(p, c) : Textos.normalizar(c).equals(Textos.normalizar(soloCoordinador));
        Map<String, String> menciones = new LinkedHashMap<>();
        Map<String, String> textoCoordinador = new LinkedHashMap<>();
        java.util.function.Function<String, String> etiqueta = nombre -> textoCoordinador.computeIfAbsent(nombre, n -> {
            String correo = informe.correos().get(n);
            if (correo == null || correo.isBlank()) {
                return n;
            }
            String texto = "<at>" + n + "</at>";
            menciones.put(texto, correo);
            return texto;
        });

        // Asesores de bases asignadas
        List<InformeAvance.FilaAgente> asesores = new ArrayList<>(informe.asignadas().stream()
                .filter(f -> deCoordinador.test(f.coordinador()))
                .filter(f -> p.soloPorDebajoDe() == null || f.porcentaje() * 100 < p.soloPorDebajoDe())
                .toList());
        asesores.sort(orden(p, InformeAvance.FilaAgente::coordinador, InformeAvance.FilaAgente::porcentaje,
                InformeAvance.FilaAgente::gestionados, InformeAvance.FilaAgente::nombre));
        Pintor pintorAsesores = new Pintor(p, asesores.stream().map(InformeAvance.FilaAgente::porcentaje).toList());
        List<Map<String, Object>> listaAsesores = new ArrayList<>();
        for (InformeAvance.FilaAgente f : asesores) {
            Map<String, Object> m = fila();
            m.put("ext", f.ext());
            m.put("nombre", f.nombre());
            m.put("coordinador", f.coordinador());
            m.put("cargados", num(f.cargados()));
            m.put("pendientes", num(f.pendientes()));
            m.put("gestionados", num(f.gestionados()));
            m.put("porcentaje", pct(f.porcentaje()));
            pintorAsesores.pintar(m, f.porcentaje());
            listaAsesores.add(m);
        }

        // Asesores de bases free
        List<InformeAvance.FilaFree> free = new ArrayList<>(informe.free().stream()
                .filter(f -> deCoordinador.test(f.coordinador())).toList());
        free.sort(orden(p, InformeAvance.FilaFree::coordinador, InformeAvance.FilaFree::participacion,
                InformeAvance.FilaFree::gestionados, InformeAvance.FilaFree::nombre));
        Pintor pintorFree = new Pintor(p, free.stream().map(InformeAvance.FilaFree::participacion).toList());
        List<Map<String, Object>> listaFree = new ArrayList<>();
        for (InformeAvance.FilaFree f : free) {
            Map<String, Object> m = fila();
            m.put("ext", f.ext());
            m.put("nombre", f.nombre());
            m.put("coordinador", f.coordinador());
            m.put("gestionados", num(f.gestionados()));
            m.put("participacion", pct(f.participacion()));
            pintorFree.pintar(m, f.participacion());
            listaFree.add(m);
        }

        // Coordinadores
        List<InformeAvance.FilaCoordinador> coords = informe.coordinadores().stream()
                .filter(f -> deCoordinador.test(f.coordinador())).toList();
        boolean hayAsignadas = informe.hayAsignadas();
        Pintor pintorCoord = new Pintor(p, coords.stream().map(InformeAvance.FilaCoordinador::porcentaje).toList());
        List<Map<String, Object>> listaCoord = new ArrayList<>();
        for (InformeAvance.FilaCoordinador f : coords) {
            Map<String, Object> m = fila();
            m.put("coordinador", etiqueta.apply(f.coordinador()));
            m.put("coordinador_nombre", f.coordinador());
            m.put("agentes", num(f.agentes()));
            m.put("cargados", num(f.cargados()));
            m.put("pendientes", num(f.pendientes()));
            m.put("gestionados", num(f.gestionados()));
            m.put("porcentaje", hayAsignadas && f.cargados() > 0 ? pct(f.porcentaje()) : "—");
            m.put("gestionados_free", num(f.gestionadosFree()));
            pintorCoord.pintar(m, f.porcentaje());
            if (!hayAsignadas || f.cargados() == 0) {
                m.put("color", "default");
                m.put("color_texto", "Default");
            }
            listaCoord.add(m);
        }

        // Campañas (siempre las del avance completo) y su total
        List<InformeAvance.FilaCampana> camps = new ArrayList<>(informe.campanas());
        Pintor pintorCamp = new Pintor(p, camps.stream().map(InformeAvance.FilaCampana::porcentaje).toList());
        if (camps.size() > 1) {
            camps.add(informe.total());
        }
        List<Map<String, Object>> listaCamp = new ArrayList<>();
        for (InformeAvance.FilaCampana c : camps) {
            boolean total = c.campaignId().isEmpty();
            Map<String, Object> m = fila();
            m.put("id", c.campaignId());
            m.put("campana", c.nombre());
            m.put("tipo", total ? "" : c.tipo());
            m.put("cargados", num(c.cargados()));
            m.put("pendientes", num(c.pendientes()));
            m.put("gestionados", num(c.gestionados()));
            m.put("porcentaje", pct(c.porcentaje()));
            m.put("es_total", total);
            m.put("peso", total ? "Bolder" : "Default");
            pintorCamp.pintar(m, c.porcentaje());
            listaCamp.add(m);
        }

        InformeAvance.FilaCampana total = informe.total();
        Map<String, Object> raiz = new LinkedHashMap<>();
        raiz.put("operacion", informe.operacion());
        raiz.put("fecha", FECHA.format(informe.fecha()));
        raiz.put("hora", HORA.format(informe.fecha()));
        raiz.put("campanas", String.join(", ", informe.campanas().stream().map(InformeAvance.FilaCampana::nombre).toList()));
        raiz.put("total_cargados", num(total.cargados()));
        raiz.put("total_pendientes", num(total.pendientes()));
        raiz.put("total_gestionados", num(total.gestionados()));
        raiz.put("total_porcentaje", pct(total.porcentaje()));
        raiz.put("coordinadores", String.join(", ", coords.stream().map(f -> etiqueta.apply(f.coordinador())).toList()));
        raiz.put("coordinador", soloCoordinador == null ? "" : etiqueta.apply(soloCoordinador));
        raiz.put("por_coordinador", soloCoordinador != null);
        raiz.put("parte", "");
        return new Datos(raiz, listaCamp, listaAsesores, listaFree, listaCoord, menciones);
    }

    private static Map<String, Object> fila() {
        return new LinkedHashMap<>();
    }

    private static <T> Comparator<T> orden(PlantillaAvance p, java.util.function.Function<T, String> coordinador,
                                           ToDoubleFunction<T> porcentaje, java.util.function.ToIntFunction<T> gestionados,
                                           java.util.function.Function<T, String> nombre) {
        Comparator<T> porNombre = Comparator.comparing(t -> Textos.normalizar(nombre.apply(t)));
        return switch (p.orden()) {
            case MENOR_PORCENTAJE -> Comparator.comparingDouble(porcentaje).thenComparing(porNombre);
            case MAYOR_PORCENTAJE -> Comparator.comparingDouble(porcentaje).reversed().thenComparing(porNombre);
            case MAS_GESTIONADOS -> Comparator.comparingInt(gestionados).reversed().thenComparing(porNombre);
            case NOMBRE -> porNombre;
            case COORDINADOR -> Comparator.comparing((T t) -> ordenCoordinador(coordinador.apply(t)))
                    .thenComparingDouble(porcentaje).thenComparing(porNombre);
        };
    }

    private static String ordenCoordinador(String c) {
        return (InformeAvance.SIN_PLANTA.equals(c) ? "~" : "") + Textos.normalizar(c);
    }

    /** Color del % según la plantilla: relativo a la tabla, por rangos fijos o sin color. */
    private static final class Pintor {
        private final PlantillaAvance p;
        private final double min;
        private final double max;

        Pintor(PlantillaAvance p, List<Double> valores) {
            this.p = p;
            this.min = valores.stream().mapToDouble(Double::doubleValue).min().orElse(0);
            this.max = valores.stream().mapToDouble(Double::doubleValue).max().orElse(0);
        }

        void pintar(Map<String, Object> fila, double valor) {
            String estilo = color(p, valor, min, max);
            fila.put("color", estilo);
            fila.put("color_texto", switch (estilo) {
                case "attention" -> "Attention";
                case "warning" -> "Warning";
                case "good" -> "Good";
                default -> "Default";
            });
        }
    }

    static String color(PlantillaAvance p, double valor, double min, double max) {
        if (p.colores() == Colores.NINGUNO) {
            return "default";
        }
        if (p.colores() == Colores.FIJO) {
            double v = valor * 100;
            return v < p.rojoHasta() ? "attention" : v < p.amarilloHasta() ? "warning" : "good";
        }
        if (max <= min) {
            return valor <= 0 ? "attention" : "good";
        }
        double posicion = (valor - min) / (max - min);
        return posicion < 1.0 / 3 ? "attention" : posicion < 2.0 / 3 ? "warning" : "good";
    }

    // --------------------------------------------------------------- partir

    /**
     * Renderiza con todas las filas; si no cabe, reparte asesores (asignadas y free) en k partes:
     * las campañas van en la primera y los coordinadores en la última.
     */
    private static void partir(JsonNode molde, Datos d, List<byte[]> mensajes, List<JsonNode> tarjetas, Set<String> advertencias) {
        int maxFilas = Math.max(d.asesores().size(), d.free().size());
        for (int k = 1; ; k++) {
            List<JsonNode> partes = new ArrayList<>();
            List<byte[]> bytes = new ArrayList<>();
            Set<String> avisos = new LinkedHashSet<>();
            boolean caben = true;
            for (int i = 0; i < k; i++) {
                Map<String, Object> raiz = new LinkedHashMap<>(d.raiz());
                List<Map<String, Object>> asesores = tajada(d.asesores(), i, k);
                List<Map<String, Object>> free = tajada(d.free(), i, k);
                List<Map<String, Object>> campanas = i == 0 ? d.campanas() : List.of();
                List<Map<String, Object>> coordinadores = i == k - 1 ? d.coordinadores() : List.of();
                raiz.put("lista_campanas", campanas);
                raiz.put("lista_asesores", asesores);
                raiz.put("lista_free", free);
                raiz.put("lista_coordinadores", coordinadores);
                raiz.put("hay_campanas", !campanas.isEmpty());
                raiz.put("hay_asesores", !asesores.isEmpty());
                raiz.put("hay_free", !free.isEmpty());
                raiz.put("hay_coordinadores", !coordinadores.isEmpty());
                raiz.put("parte", k > 1 ? " · parte " + (i + 1) + " de " + k : "");
                MotorPlantillas.Resultado r = MOTOR.renderizar(molde, raiz);
                avisos.addAll(r.advertencias());
                JsonNode tarjeta = conMenciones(r.tarjeta(), d.menciones(), avisos);
                byte[] b = mensaje(tarjeta);
                if (b.length > LIMITE_BYTES && k <= maxFilas) {
                    caben = false;
                    break;
                }
                partes.add(tarjeta);
                bytes.add(b);
            }
            if (caben) {
                tarjetas.addAll(partes);
                mensajes.addAll(bytes);
                advertencias.addAll(avisos);
                if (bytes.stream().anyMatch(b -> b.length > LIMITE_BYTES)) {
                    advertencias.add("El mensaje es muy grande para Teams incluso partido; revisa la plantilla.");
                }
                return;
            }
        }
    }

    private static <T> List<T> tajada(List<T> lista, int i, int k) {
        int tamano = (lista.size() + k - 1) / k;
        int desde = Math.min(lista.size(), i * tamano);
        int hasta = Math.min(lista.size(), desde + tamano);
        return lista.subList(desde, hasta);
    }

    /** Teams solo etiqueta si cada &lt;at&gt;Nombre&lt;/at&gt; tiene su entidad con el correo. */
    private static JsonNode conMenciones(JsonNode tarjeta, Map<String, String> menciones, Set<String> avisos) {
        if (!(tarjeta instanceof ObjectNode obj)) {
            return tarjeta;
        }
        Set<String> usadas = new LinkedHashSet<>();
        recolectar(tarjeta, usadas);
        ObjectNode msteams = obj.has("msteams") && obj.get("msteams").isObject()
                ? (ObjectNode) obj.get("msteams") : obj.putObject("msteams");
        ArrayNode entidades = msteams.putArray("entities");
        Set<String> sinCorreo = new HashSet<>();
        for (String texto : usadas) {
            String correo = menciones.get(texto);
            if (correo == null) {
                sinCorreo.add(texto);
                continue;
            }
            ObjectNode e = entidades.addObject();
            e.put("type", "mention");
            e.put("text", texto);
            ObjectNode m = e.putObject("mentioned");
            m.put("id", correo);
            m.put("name", texto.substring(4, texto.length() - 5));
        }
        sinCorreo.forEach(t -> avisos.add(t + " no es un coordinador de la planta activa; Teams lo mostrará sin etiquetar."));
        return tarjeta;
    }

    private static void recolectar(JsonNode nodo, Set<String> usadas) {
        if (nodo.isTextual()) {
            Matcher m = MENCION.matcher(nodo.asText());
            while (m.find()) {
                usadas.add(m.group());
            }
        } else if (nodo.isContainerNode()) {
            nodo.forEach(h -> recolectar(h, usadas));
        }
    }

    static byte[] mensaje(JsonNode tarjeta) {
        ObjectNode mensaje = J.objectNode();
        mensaje.put("type", "message");
        ObjectNode adjunto = mensaje.putArray("attachments").addObject();
        adjunto.put("contentType", "application/vnd.microsoft.card.adaptive");
        adjunto.putNull("contentUrl");
        adjunto.set("content", tarjeta);
        try {
            return MAPPER.writeValueAsString(mensaje).getBytes(StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo armar el mensaje de avance", e);
        }
    }

    // --------------------------------------------------------- modo visual

    /** El formulario del modo visual convertido en plantilla de Adaptive Card. */
    public static ObjectNode generarVisual(PlantillaAvance p) {
        ObjectNode t = J.objectNode();
        t.put("$schema", "http://adaptivecards.io/schemas/adaptive-card.json");
        t.put("type", "AdaptiveCard");
        t.put("version", "1.5");
        ArrayNode body = t.putArray("body");
        if (!p.titulo().isBlank()) {
            body.add(texto(variables(p.titulo())).put("size", "Large").put("weight", "Bolder").put("color", p.colorTitulo().adaptive()));
        }
        if (!p.subtitulo().isBlank()) {
            body.add(texto(variables(p.subtitulo()) + "${parte}").put("isSubtle", true).put("spacing", "None"));
        } else {
            body.add(texto("${parte}").put("isSubtle", true).put("spacing", "None").put("$when", "${parte}"));
        }
        if (p.envio() == Envio.POR_COORDINADOR) {
            body.add(texto(variables(p.encabezadoCoordinador())).put("size", "Medium").put("weight", "Bolder"));
        } else if (!p.lineaCoordinadores().isBlank()) {
            body.add(texto(variables(p.lineaCoordinadores())).put("$when", "${coordinadores}"));
        }
        if (!p.mensaje().isBlank()) {
            body.add(texto(variables(p.mensaje())));
        }
        for (Bloque b : p.bloques()) {
            List<Columna> visibles = b.columnas().stream().filter(Columna::visible).toList();
            if (!b.visible() || visibles.isEmpty()) {
                continue;
            }
            ObjectNode contenedor = J.objectNode().put("type", "Container").put("spacing", "Medium")
                    .put("$when", "${hay_" + nombreLista(b.tipo()) + "}");
            ArrayNode items = contenedor.putArray("items");
            if (!b.titulo().isBlank()) {
                items.add(texto(variables(b.titulo())).put("weight", "Bolder"));
            }
            items.add(tabla(b.tipo(), visibles));
            body.add(contenedor);
        }
        if (!p.piePagina().isBlank()) {
            body.add(texto(variables(p.piePagina())).put("size", "Small").put("isSubtle", true));
        }
        t.putObject("msteams").put("width", "Full");
        return t;
    }

    private static String nombreLista(TipoBloque tipo) {
        return tipo.lista().substring("lista_".length());
    }

    private static ObjectNode tabla(TipoBloque tipo, List<Columna> columnas) {
        ObjectNode tabla = J.objectNode();
        tabla.put("type", "Table");
        tabla.put("gridStyle", "accent");
        tabla.put("firstRowAsHeaders", true);
        tabla.put("showGridLines", true);
        ArrayNode cols = tabla.putArray("columns");
        for (Columna c : columnas) {
            cols.addObject().put("width", tipo.campo(c.campo()).ancho());
        }
        ArrayNode filas = tabla.putArray("rows");
        ObjectNode cabecera = filas.addObject().put("type", "TableRow").put("style", "accent");
        ArrayNode celdas = cabecera.putArray("cells");
        for (Columna c : columnas) {
            celdas.add(celda(c.titulo(), "Bolder", null));
        }
        ObjectNode fila = filas.addObject().put("$data", "${" + tipo.lista() + "}").put("type", "TableRow");
        ArrayNode celdasFila = fila.putArray("cells");
        for (Columna c : columnas) {
            Campo campo = tipo.campo(c.campo());
            String peso = tipo == TipoBloque.CAMPANAS ? "${peso}" : null;
            if (campo.esPorcentaje()) {
                ObjectNode celda = celda("${" + campo.variable() + "}", "Bolder", "${color_texto}");
                celda.put("style", "${color}");
                celdasFila.add(celda);
            } else {
                celdasFila.add(celda("${" + campo.variable() + "}", peso, null));
            }
        }
        return tabla;
    }

    private static ObjectNode celda(String texto, String peso, String color) {
        ObjectNode celda = J.objectNode().put("type", "TableCell");
        ObjectNode tb = celda.putArray("items").addObject().put("type", "TextBlock").put("text", texto)
                .put("size", "Small").put("wrap", true);
        if (peso != null) {
            tb.put("weight", peso);
        }
        if (color != null) {
            tb.put("color", color);
        }
        return celda;
    }

    private static ObjectNode texto(String t) {
        return J.objectNode().put("type", "TextBlock").put("text", t).put("wrap", true);
    }

    /** "{operacion}" (sintaxis fácil del editor visual) -> "${operacion}". */
    static String variables(String texto) {
        return texto.replaceAll("(?<!\\$)\\{([A-Za-z_][A-Za-z0-9_.]*)}", "\\${$1}");
    }

    static String num(int n) {
        return String.valueOf(n);
    }

    static String pct(double p) {
        return Math.round(p * 100) + "%";
    }
}
