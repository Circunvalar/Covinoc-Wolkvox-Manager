package com.covinoc.wolkvox.tarjeta;

import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Campo;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Columna;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * Convierte la configuración del editor visual en una plantilla de Adaptive Card (con ${...},
 * $data y $when). Así el modo visual y el avanzado usan el mismo motor, y "pasar a modo
 * avanzado" es simplemente mostrar esta plantilla.
 */
public final class GeneradorPlantillaVisual {

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private GeneradorPlantillaVisual() {
    }

    public static ObjectNode generar(PlantillaTarjeta p) {
        ObjectNode tarjeta = JSON.objectNode();
        tarjeta.put("$schema", "http://adaptivecards.io/schemas/adaptive-card.json");
        tarjeta.put("type", "AdaptiveCard");
        tarjeta.put("version", "1.4");
        ArrayNode cuerpo = tarjeta.putArray("body");

        // Encabezado normal: cuando hay alertas de tiempo
        cuerpo.add(texto(variables(p.titulo())).put("size", "Large").put("weight", "Bolder")
                .put("color", p.colorTitulo().adaptive()).put("$when", "${hay_alertas}"));
        if (!p.subtitulo().isBlank()) {
            cuerpo.add(texto(variables(p.subtitulo())).put("isSubtle", true).put("spacing", "None").put("$when", "${hay_alertas}"));
        }
        if (!p.mensaje().isBlank()) {
            cuerpo.add(texto(variables(p.mensaje())).put("$when", "${hay_alertas}"));
        }
        // Tarjeta de solo desconexiones (botón "Reportar"): su propio título, sin conteo de alertas
        cuerpo.add(texto(variables(p.tituloSoloDesconexiones())).put("size", "Large").put("weight", "Bolder")
                .put("color", "Attention").put("$when", "${!hay_alertas}"));
        cuerpo.add(texto("${operacion} · ${fecha} ${hora}").put("isSubtle", true).put("spacing", "None").put("$when", "${!hay_alertas}"));

        List<Columna> visibles = p.columnas().stream().filter(Columna::visible).toList();
        ObjectNode filaAlerta = fila(visibles, p.resaltarExceso()).put("$data", "${alertas}");
        ObjectNode contenedor = JSON.objectNode().put("type", "Container").put("separator", true).put("spacing", "Medium");
        ArrayNode items = contenedor.putArray("items");
        if (p.agruparPorCoordinador()) {
            contenedor.put("$data", "${grupos}");
            items.add(texto(variables(p.encabezadoGrupo())).put("size", "Medium").put("weight", "Bolder"));
        }
        // Primero las alertas de tiempo y debajo, aparte, las desconexiones (sin límite ni exceso)
        ObjectNode tiempos = JSON.objectNode().put("type", "Container").put("$when", "${hay_alertas}").put("spacing", "Small");
        tiempos.putArray("items").add(encabezado(visibles)).add(filaAlerta);
        items.add(tiempos);
        items.add(bloqueDesconexiones(p));
        cuerpo.add(contenedor);

        cuerpo.add(texto("… y ${mas_alertas} alerta(s) más. Ver el Excel del reporte.")
                .put("$when", "${hay_mas}").put("size", "Small").put("isSubtle", true));
        if (!p.piePagina().isBlank()) {
            cuerpo.add(texto(variables(p.piePagina())).put("size", "Small").put("isSubtle", true).put("$when", "${hay_alertas}"));
        }

        tarjeta.putObject("msteams").put("width", "Full");
        return tarjeta;
    }

    /** Bloque aparte con las desconexiones: solo desde qué hora y cuánto tiempo lleva cada agente. */
    private static ObjectNode bloqueDesconexiones(PlantillaTarjeta p) {
        ObjectNode bloque = JSON.objectNode().put("type", "Container").put("$when", "${hay_desconexiones}").put("spacing", "Medium");
        ArrayNode items = bloque.putArray("items");
        items.add(texto(variables(p.tituloDesconexiones())).put("size", "Small").put("weight", "Bolder").put("color", "Attention"));
        items.add(texto(variables(p.lineaDesconexion())).put("$data", "${desconexiones}").put("size", "Small").put("spacing", "Small"));
        items.add(texto(variables(p.textoMasDesconexiones())).put("$when", "${hay_mas_desconexiones}")
                .put("size", "Small").put("isSubtle", true).put("spacing", "Small"));
        return bloque;
    }

    /** "{operacion}" (sintaxis fácil del editor visual) -> "${operacion}" (sintaxis de plantillas). */
    static String variables(String texto) {
        return texto.replaceAll("(?<!\\$)\\{([A-Za-z_][A-Za-z0-9_.]*)}", "\\${$1}");
    }

    private static ObjectNode encabezado(List<Columna> columnas) {
        ObjectNode fila = JSON.objectNode().put("type", "ColumnSet").put("spacing", "Small");
        ArrayNode cols = fila.putArray("columns");
        for (Columna c : columnas) {
            cols.add(columna(c.campo(), texto(c.titulo()).put("weight", "Bolder").put("size", "Small")));
        }
        return fila;
    }

    private static ObjectNode fila(List<Columna> columnas, boolean resaltarExceso) {
        ObjectNode fila = JSON.objectNode().put("type", "ColumnSet").put("spacing", "Small");
        ArrayNode cols = fila.putArray("columns");
        for (Columna c : columnas) {
            ObjectNode celda = texto("${" + c.campo().variable() + "}").put("size", "Small");
            if (resaltarExceso && c.campo() == Campo.EXCESO) {
                celda.put("color", "Attention").put("weight", "Bolder");
            }
            cols.add(columna(c.campo(), celda));
        }
        return fila;
    }

    private static ObjectNode columna(Campo campo, ObjectNode contenido) {
        ObjectNode col = JSON.objectNode().put("type", "Column").put("width", String.valueOf(campo.ancho()));
        col.putArray("items").add(contenido);
        return col;
    }

    private static ObjectNode texto(String t) {
        return JSON.objectNode().put("type", "TextBlock").put("text", t).put("wrap", true);
    }
}
