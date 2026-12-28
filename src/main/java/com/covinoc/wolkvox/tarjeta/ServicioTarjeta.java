package com.covinoc.wolkvox.tarjeta;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.notificacion.ResumenAlertas;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Arma el mensaje de Teams a partir de la plantilla de la operación. Lo usan el envío real, la
 * vista previa del editor y el botón "Enviar prueba", así lo que se ve es lo que llega.
 */
@ApplicationScoped
public class ServicioTarjeta {

    /** Teams rechaza mensajes de más de ~28 KB; se deja margen. */
    static final int LIMITE_BYTES = 25_000;
    private static final Pattern MENCION = Pattern.compile("<at>(.*?)</at>");

    @Inject
    ObjectMapper mapper;

    private final MotorPlantillas motor = new MotorPlantillas();

    /** Mensaje listo para el webhook + la tarjeta sola (para la vista previa) + avisos para el editor. */
    public record Renderizado(ObjectNode mensaje, JsonNode tarjeta, byte[] bytes, int filasMostradas,
                              List<String> advertencias) {
    }

    public Renderizado renderizar(PlantillaTarjeta plantilla, ResumenAlertas resumen) {
        PlantillaTarjeta p = plantilla.normalizada();
        JsonNode molde = molde(p);
        int filas = p.maxFilas();
        while (true) {
            Renderizado r = renderizarCon(molde, p, resumen, filas);
            if (r.bytes().length <= LIMITE_BYTES || filas <= 1) {
                return r;
            }
            filas = Math.max(1, filas / 2);
        }
    }

    private Renderizado renderizarCon(JsonNode molde, PlantillaTarjeta p, ResumenAlertas resumen, int filas) {
        DatosTarjeta.Datos datos = DatosTarjeta.construir(resumen, filas, p.textoSinCoordinador(), p.maxDesconexiones());
        MotorPlantillas.Resultado resultado = motor.renderizar(molde, datos.raiz());
        List<String> advertencias = new ArrayList<>(resultado.advertencias());

        JsonNode tarjeta = resultado.tarjeta();
        if (tarjeta instanceof ObjectNode obj) {
            ObjectNode msteams = obj.has("msteams") && obj.get("msteams").isObject()
                    ? (ObjectNode) obj.get("msteams") : obj.putObject("msteams");
            msteams.set("entities", entidades(tarjeta, datos, advertencias));
        }

        ObjectNode mensaje = JsonNodeFactory.instance.objectNode();
        mensaje.put("type", "message");
        ObjectNode adjunto = mensaje.putArray("attachments").addObject();
        adjunto.put("contentType", "application/vnd.microsoft.card.adaptive");
        adjunto.putNull("contentUrl");
        adjunto.set("content", tarjeta);
        try {
            byte[] bytes = mapper.writeValueAsString(mensaje).getBytes(StandardCharsets.UTF_8);
            if (filas < p.maxFilas()) {
                advertencias.add("La tarjeta era muy grande para Teams; se mostraron " + filas + " filas.");
            }
            return new Renderizado(mensaje, tarjeta, bytes, filas, advertencias);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo armar la tarjeta", e);
        }
    }

    /** Teams solo etiqueta si cada &lt;at&gt;Nombre&lt;/at&gt; tiene su entidad con el correo. */
    private static ArrayNode entidades(JsonNode tarjeta, DatosTarjeta.Datos datos, List<String> advertencias) {
        Set<String> usadas = new LinkedHashSet<>();
        recolectarMenciones(tarjeta, usadas);
        ArrayNode lista = JsonNodeFactory.instance.arrayNode();
        for (String texto : usadas) {
            String correo = datos.menciones().get(texto);
            if (correo == null) {
                advertencias.add(texto + " no corresponde a ningún coordinador de la planta activa; Teams lo mostrará sin etiquetar.");
                continue;
            }
            ObjectNode e = lista.addObject();
            e.put("type", "mention");
            e.put("text", texto);
            ObjectNode mencionado = e.putObject("mentioned");
            mencionado.put("id", correo);
            mencionado.put("name", texto.substring(4, texto.length() - 5));
        }
        return lista;
    }

    private static void recolectarMenciones(JsonNode nodo, Set<String> usadas) {
        if (nodo.isTextual()) {
            Matcher m = MENCION.matcher(nodo.asText());
            while (m.find()) {
                usadas.add(m.group());
            }
        } else if (nodo.isContainerNode()) {
            nodo.forEach(hijo -> recolectarMenciones(hijo, usadas));
        }
    }

    /** Plantilla de Adaptive Card que se usa: la del JSON avanzado o la generada por el editor visual. */
    public JsonNode molde(PlantillaTarjeta p) {
        if (p.modo() == Modo.AVANZADO) {
            return leerJsonAvanzado(p.jsonAvanzado());
        }
        return GeneradorPlantillaVisual.generar(p);
    }

    /** Para el botón "Pasar a modo avanzado": la plantilla del modo visual como JSON editable. */
    public String comoJsonAvanzado(PlantillaTarjeta plantilla) {
        try {
            return mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(GeneradorPlantillaVisual.generar(plantilla.normalizada()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Valida la plantilla antes de guardarla (y la deja normalizada). */
    public PlantillaTarjeta validar(PlantillaTarjeta plantilla) {
        if (plantilla == null) {
            throw new ValidacionException("Falta la plantilla de la tarjeta.");
        }
        PlantillaTarjeta p = plantilla.normalizada();
        List<String> errores = new ArrayList<>();
        if (p.titulo().length() > 300 || p.subtitulo().length() > 500 || p.mensaje().length() > 2000
                || p.piePagina().length() > 500 || p.encabezadoGrupo().length() > 300
                || p.tituloDesconexiones().length() > 300 || p.lineaDesconexion().length() > 500
                || p.tituloSoloDesconexiones().length() > 300 || p.textoMasDesconexiones().length() > 300) {
            errores.add("Algún texto de la tarjeta es demasiado largo.");
        }
        if (p.modo() == Modo.VISUAL && p.columnas().stream().noneMatch(PlantillaTarjeta.Columna::visible)) {
            errores.add("Deja visible al menos una columna.");
        }
        if (p.modo() == Modo.AVANZADO) {
            if (p.jsonAvanzado() == null || p.jsonAvanzado().length() > 50_000) {
                errores.add("El JSON avanzado está vacío o es demasiado grande (máx. 50.000 caracteres).");
            } else {
                leerJsonAvanzado(p.jsonAvanzado());
            }
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        return p;
    }

    private JsonNode leerJsonAvanzado(String json) {
        if (json == null || json.isBlank()) {
            throw new ValidacionException("Escribe el JSON de la tarjeta o vuelve al modo visual.");
        }
        JsonNode nodo;
        try {
            nodo = mapper.readTree(json);
        } catch (JsonProcessingException e) {
            String donde = e.getLocation() == null ? ""
                    : " (línea " + e.getLocation().getLineNr() + ", columna " + e.getLocation().getColumnNr() + ")";
            throw new ValidacionException("El JSON tiene un error" + donde + ": " + e.getOriginalMessage());
        }
        if (!nodo.isObject() || !"AdaptiveCard".equals(nodo.path("type").asText())) {
            throw new ValidacionException("El JSON debe ser una Adaptive Card: un objeto con \"type\": \"AdaptiveCard\".");
        }
        return nodo;
    }

    public String aJson(PlantillaTarjeta p) {
        try {
            return mapper.writeValueAsString(p);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    public PlantillaTarjeta desdeJson(String json) {
        if (json == null || json.isBlank()) {
            return PlantillaTarjeta.porDefecto();
        }
        try {
            return mapper.readValue(json, PlantillaTarjeta.class).normalizada();
        } catch (JsonProcessingException e) {
            return PlantillaTarjeta.porDefecto();
        }
    }

    /** Datos de ejemplo para la vista previa y la prueba de envío. */
    public static ResumenAlertas ejemplo(String operacion, LocalDateTime fecha) {
        Contacto laura = new Contacto("Laura Martínez", "laura.martinez@empresa.com");
        Contacto jorge = new Contacto("Jorge Ramírez", "jorge.ramirez@empresa.com");
        List<Infraccion> lista = List.of(
                infraccion("1005", "Sofía Torres", "Break", TipoRegla.ESTADO, "Break", 1862, 900, null, "Ventas"),
                infraccion("1002", "Luis Pérez", "Ready", TipoRegla.METRICA, "acw_time", 2470, 1800, laura, "Retención"),
                infraccion("1001", "Ana Gómez", "Break", TipoRegla.ESTADO, "Break", 1361, 900, laura, "Ventas"),
                infraccion("1003", "María Rojas", "Baño", TipoRegla.ESTADO, "Baño", 435, 300, jorge, "Ventas"),
                infraccion("1003", "María Rojas", "Baño", TipoRegla.METRICA, "aht_time", 542, 480, jorge, "Ventas"),
                infraccion("1007", "Pedro Díaz", "Desconectado", TipoRegla.DESCONEXION, "11:20", 2820, 1800, jorge, "Ventas"));
        return new ResumenAlertas(operacion, fecha, OrigenReporte.MANUAL, lista, "alertas_ejemplo.xlsx",
                List.of("Ventas", "Retención"), 23, 9);
    }

    private static Infraccion infraccion(String id, String nombre, String estado, TipoRegla tipo, String regla,
                                         long valor, long umbral, Contacto coordinador, String skill) {
        Agente agente = new Agente(id, nombre, estado, valor, JsonNodeFactory.instance.objectNode());
        return new Infraccion(agente, tipo, regla, valor, umbral,
                coordinador == null ? null : new Asignacion(id, nombre, coordinador), List.of(skill));
    }
}
