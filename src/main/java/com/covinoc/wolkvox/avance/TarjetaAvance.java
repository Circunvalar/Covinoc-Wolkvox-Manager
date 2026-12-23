package com.covinoc.wolkvox.avance;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Tarjeta de Teams (Adaptive Card 1.5, elemento Table) con la misma tabla del Excel: EXT, NOMBRE,
 * COORDINADOR, CARGADOS, PENDIENTE, GESTIONADOS y %, con el % en rojo, amarillo o verde según su
 * lugar entre el más bajo y el más alto (como la escala de color del Excel).
 * <p>
 * Teams no acepta tarjetas de más de unos 28 KB: si no cabe, se parte en varios mensajes
 * ("parte 1 de 3"...), y cada uno repite el encabezado de la tabla.
 */
public final class TarjetaAvance {

    static final int LIMITE_BYTES = 24_000;
    private static final JsonNodeFactory J = JsonNodeFactory.instance;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private TarjetaAvance() {
    }

    /** Una tabla de la tarjeta: encabezado, anchos, filas y la columna del % (o -1). */
    private record Tabla(String titulo, List<String> encabezado, int[] anchos, List<List<String>> filas,
                         List<Double> porcentajes, int columnaPorcentaje) {
    }

    /** Los mensajes listos para enviar al enlace de Teams, en orden. */
    public static List<byte[]> mensajes(InformeAvance informe) {
        List<Tabla> tablas = new ArrayList<>();
        tablas.add(tablaCampanas(informe));
        if (informe.hayAsignadas()) {
            tablas.add(tabla("Bases asignadas", List.of("EXT", "NOMBRE", "COORDINADOR", "CARGADOS", "PENDIENTE", "GESTIONADOS", "%"),
                    new int[]{2, 6, 6, 3, 3, 3, 2}, informe.asignadas(), 6, InformeAvance.FilaAgente::porcentaje,
                    f -> List.of(f.ext(), f.nombre(), f.coordinador(), num(f.cargados()), num(f.pendientes()),
                            num(f.gestionados()), pct(f.porcentaje()))));
        }
        if (informe.hayFree()) {
            tablas.add(tabla("Bases free", List.of("EXT", "NOMBRE", "COORDINADOR", "GESTIONADOS", "% DEL TOTAL"),
                    new int[]{2, 6, 6, 3, 3}, informe.free(), 4, InformeAvance.FilaFree::participacion,
                    f -> List.of(f.ext(), f.nombre(), f.coordinador(), num(f.gestionados()), pct(f.participacion()))));
        }
        tablas.add(tablaCoordinadores(informe));

        String subtitulo = informe.operacion() + " · " + FECHA.format(informe.fecha());
        List<ObjectNode> tarjetas = new ArrayList<>();
        ObjectNode actual = nueva(subtitulo);
        for (Tabla t : tablas) {
            ObjectNode tablaNodo = null;
            double[] rango = rango(t.porcentajes());
            for (int i = 0; i < t.filas().size(); i++) {
                if (tablaNodo == null) {
                    tablaNodo = abrirTabla(actual, t);
                }
                ObjectNode fila = fila(t, i, rango);
                ((ArrayNode) tablaNodo.get("rows")).add(fila);
                if (bytes(actual) > LIMITE_BYTES && ((ArrayNode) tablaNodo.get("rows")).size() > 2) {
                    // No cabe: se quita y sigue en otra tarjeta
                    ((ArrayNode) tablaNodo.get("rows")).remove(((ArrayNode) tablaNodo.get("rows")).size() - 1);
                    tarjetas.add(actual);
                    actual = nueva(subtitulo);
                    tablaNodo = abrirTabla(actual, t);
                    ((ArrayNode) tablaNodo.get("rows")).add(fila);
                }
            }
        }
        tarjetas.add(actual);
        List<byte[]> mensajes = new ArrayList<>();
        for (int i = 0; i < tarjetas.size(); i++) {
            ObjectNode tarjeta = tarjetas.get(i);
            if (tarjetas.size() > 1) {
                ObjectNode sub = (ObjectNode) tarjeta.get("body").get(1);
                sub.put("text", sub.get("text").asText() + " · parte " + (i + 1) + " de " + tarjetas.size());
            }
            mensajes.add(mensaje(tarjeta));
        }
        return mensajes;
    }

    private static <T> Tabla tabla(String titulo, List<String> encabezado, int[] anchos, List<T> datos, int columnaPct,
                                   Function<T, Double> porcentaje, Function<T, List<String>> celdas) {
        List<List<String>> filas = new ArrayList<>();
        List<Double> pcts = new ArrayList<>();
        for (T d : datos) {
            filas.add(celdas.apply(d));
            pcts.add(porcentaje.apply(d));
        }
        return new Tabla(titulo, encabezado, anchos, filas, pcts, columnaPct);
    }

    private static Tabla tablaCampanas(InformeAvance informe) {
        List<InformeAvance.FilaCampana> filas = new ArrayList<>(informe.campanas());
        if (filas.size() > 1) {
            filas.add(informe.total());
        }
        return tabla("Campañas", List.of("ID", "CAMPAÑA", "TIPO", "CARGADOS", "PENDIENTE", "GESTIONADOS", "%"),
                new int[]{2, 5, 4, 3, 3, 3, 2}, filas, -1, InformeAvance.FilaCampana::porcentaje,
                c -> List.of(c.campaignId(), c.nombre(), c.campaignId().isEmpty() ? "" : c.tipo(), num(c.cargados()),
                        num(c.pendientes()), num(c.gestionados()), pct(c.porcentaje())));
    }

    private static Tabla tablaCoordinadores(InformeAvance informe) {
        boolean asignadas = informe.hayAsignadas();
        List<String> encabezado = asignadas
                ? new ArrayList<>(List.of("COORDINADOR", "AGENTES", "CARGADOS", "PENDIENTE", "GESTIONADOS", "%"))
                : new ArrayList<>(List.of("COORDINADOR", "AGENTES"));
        if (informe.hayFree()) {
            encabezado.add("GEST. FREE");
        }
        int[] anchos = new int[encabezado.size()];
        anchos[0] = 6;
        for (int i = 1; i < anchos.length; i++) {
            anchos[i] = 3;
        }
        boolean free = informe.hayFree();
        return tabla("Por coordinador", encabezado, anchos, informe.coordinadores(), asignadas ? 5 : -1,
                InformeAvance.FilaCoordinador::porcentaje, f -> {
                    List<String> c = new ArrayList<>(List.of(f.coordinador(), num(f.agentes())));
                    if (asignadas) {
                        c.addAll(List.of(num(f.cargados()), num(f.pendientes()), num(f.gestionados()), pct(f.porcentaje())));
                    }
                    if (free) {
                        c.add(num(f.gestionadosFree()));
                    }
                    return c;
                });
    }

    private static ObjectNode nueva(String subtitulo) {
        ObjectNode t = J.objectNode();
        t.put("type", "AdaptiveCard");
        t.put("$schema", "http://adaptivecards.io/schemas/adaptive-card.json");
        t.put("version", "1.5");
        t.putObject("msteams").put("width", "Full");
        ArrayNode body = t.putArray("body");
        body.addObject().put("type", "TextBlock").put("text", "📊 Avance preview").put("weight", "Bolder")
                .put("size", "Large").put("color", "Accent").put("wrap", true);
        body.addObject().put("type", "TextBlock").put("text", subtitulo).put("isSubtle", true)
                .put("spacing", "None").put("wrap", true);
        return t;
    }

    private static ObjectNode abrirTabla(ObjectNode tarjeta, Tabla t) {
        ArrayNode body = (ArrayNode) tarjeta.get("body");
        body.addObject().put("type", "TextBlock").put("text", t.titulo()).put("weight", "Bolder")
                .put("spacing", "Medium").put("wrap", true);
        ObjectNode tabla = body.addObject();
        tabla.put("type", "Table");
        tabla.put("gridStyle", "accent");
        tabla.put("firstRowAsHeaders", true);
        tabla.put("showGridLines", true);
        ArrayNode columnas = tabla.putArray("columns");
        for (int ancho : t.anchos()) {
            columnas.addObject().put("width", ancho);
        }
        ArrayNode filas = tabla.putArray("rows");
        ObjectNode cabecera = filas.addObject().put("type", "TableRow").put("style", "accent");
        ArrayNode celdas = cabecera.putArray("cells");
        for (String titulo : t.encabezado()) {
            celdas.add(celda(titulo, true, null));
        }
        return tabla;
    }

    private static ObjectNode fila(Tabla t, int i, double[] rango) {
        ObjectNode fila = J.objectNode().put("type", "TableRow");
        ArrayNode celdas = fila.putArray("cells");
        List<String> valores = t.filas().get(i);
        for (int c = 0; c < valores.size(); c++) {
            boolean esPct = c == t.columnaPorcentaje();
            celdas.add(celda(valores.get(c), esPct, esPct ? color(t.porcentajes().get(i), rango) : null));
        }
        return fila;
    }

    private static ObjectNode celda(String texto, boolean negrita, String estilo) {
        ObjectNode celda = J.objectNode().put("type", "TableCell");
        if (estilo != null) {
            celda.put("style", estilo);
        }
        ObjectNode tb = celda.putArray("items").addObject().put("type", "TextBlock").put("text", texto).put("size", "Small")
                .put("wrap", true);
        if (negrita) {
            tb.put("weight", "Bolder");
        }
        if (estilo != null) {
            // El texto también va en color: el fondo de celda de Teams es suave
            tb.put("color", switch (estilo) {
                case "attention" -> "Attention";
                case "warning" -> "Warning";
                default -> "Good";
            });
        }
        return celda;
    }

    static double[] rango(List<Double> valores) {
        double min = valores.stream().mapToDouble(Double::doubleValue).min().orElse(0);
        double max = valores.stream().mapToDouble(Double::doubleValue).max().orElse(0);
        return new double[]{min, max};
    }

    /** Rojo, amarillo o verde según el lugar del % entre el más bajo y el más alto de la tabla. */
    static String color(double valor, double[] rango) {
        if (rango[1] <= rango[0]) {
            return valor <= 0 ? "attention" : "good";
        }
        double posicion = (valor - rango[0]) / (rango[1] - rango[0]);
        return posicion < 1.0 / 3 ? "attention" : posicion < 2.0 / 3 ? "warning" : "good";
    }

    private static String num(int n) {
        return String.valueOf(n);
    }

    static String pct(double p) {
        return Math.round(p * 100) + "%";
    }

    private static int bytes(ObjectNode tarjeta) {
        return mensaje(tarjeta).length;
    }

    private static byte[] mensaje(ObjectNode tarjeta) {
        ObjectNode mensaje = J.objectNode();
        mensaje.put("type", "message");
        ObjectNode adjunto = mensaje.putArray("attachments").addObject();
        adjunto.put("contentType", "application/vnd.microsoft.card.adaptive");
        adjunto.putNull("contentUrl");
        adjunto.set("content", tarjeta);
        try {
            return MAPPER.writeValueAsString(mensaje).getBytes(StandardCharsets.UTF_8);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo armar la tarjeta de avance", e);
        }
    }
}
