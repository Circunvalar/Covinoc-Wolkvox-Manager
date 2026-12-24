package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jboss.logging.Logger;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convierte la respuesta de campaign.php?api=campaign_15 (guardada en un archivo temporal) en un
 * Excel, sin cargar todo en memoria: una primera lectura junta las columnas (incluidas las que traiga
 * solo algún registro) y una segunda escribe las filas con las 51 columnas de {@link #COLUMNAS}.
 * Todos los valores se escriben como texto para no perder ceros a la izquierda (documentos, teléfonos).
 */
public final class ConversionExporte {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern TOTAL_EN_MENSAJE = Pattern.compile("(\\d+)\\s+records?\\s+(?:were|was)\\s+found", Pattern.CASE_INSENSITIVE);
    private static final Logger LOG = Logger.getLogger(ConversionExporte.class);

    /**
     * Las 51 columnas del exporte, en su orden, con el campo de Wolkvox que va en cada una. Los nombres de
     * los campos son los de la documentación oficial de campaign.php?api=campaign_15 (colección "wolkvox
     * APIs" de Postman), que llegan en otro orden.
     */
    static final List<Map.Entry<String, String>> COLUMNAS = List.of(
            Map.entry("NOMBRE", "nombre_cliente"), Map.entry("APELLIDO", "apellido_cliente"), Map.entry("TIPOID", "tipo_doc"),
            Map.entry("ID", "id_cliente"), Map.entry("EDAD", "edad"), Map.entry("SEXO", "sexo"), Map.entry("PAIS", "pais"),
            Map.entry("DEPARTAMENTO", "departamento"), Map.entry("CIUDAD", "ciudad"), Map.entry("ZONA", "zona"),
            Map.entry("DIRECCION", "direccion"),
            Map.entry("OPT1", "opt1"), Map.entry("OPT2", "opt2"), Map.entry("OPT3", "opt3"), Map.entry("OPT4", "opt4"),
            Map.entry("OPT5", "opt5"), Map.entry("OPT6", "opt6"), Map.entry("OPT7", "opt7"), Map.entry("OPT8", "opt8"),
            Map.entry("OPT9", "opt9"), Map.entry("OPT10", "opt10"), Map.entry("OPT11", "opt11"), Map.entry("OPT12", "opt12"),
            Map.entry("TEL1", "tel1"), Map.entry("TEL2", "tel2"), Map.entry("TEL3", "tel3"), Map.entry("TEL4", "tel4"),
            Map.entry("TEL5", "tel5"), Map.entry("TEL6", "tel6"), Map.entry("TEL7", "tel7"), Map.entry("TEL8", "tel8"),
            Map.entry("TEL9", "tel9"), Map.entry("TEL10", "tel10"), Map.entry("OTROSTEL", "tel_extra"),
            Map.entry("EMAIL", "email"), Map.entry("RECALL-INFO", "rellamada_info"), Map.entry("AGENTE", "id_agent"),
            Map.entry("RESULTADOREG", "resultado"), Map.entry("FECHAFINREG", "fecha"), Map.entry("LLAMADAS", "llamadas"),
            Map.entry("IDCALL", "id_call"), Map.entry("COD01", "cod_rslt1"), Map.entry("DESC1", "description_cod1"),
            Map.entry("COD02", "cod_rslt2"), Map.entry("DESC2", "description_cod2"),
            Map.entry("COMENTARIOSACUMULADOS", "comentarios"), Map.entry("DATE_RECALL", "rellamada"),
            Map.entry("COUNT_RECALL", "rellamada_count"), Map.entry("TEL_RECALL", "rellamada_tel"),
            Map.entry("LAST_DIAL_TEL", "last_dial_tele"), Map.entry("HISTORY_TEL", "history_dial_tel"));

    /**
     * Nombres en inglés con los que los servidores reales mandan algunos campos (vistos en el log de un
     * exporte real). Se aceptan además de los de la documentación.
     */
    static final Map<String, String> NOMBRES_REALES = Map.ofEntries(
            Map.entry("customer_name", "NOMBRE"), Map.entry("customer_last_name", "APELLIDO"),
            Map.entry("id_type", "TIPOID"), Map.entry("customer_id", "ID"), Map.entry("age", "EDAD"),
            Map.entry("gender", "SEXO"), Map.entry("country", "PAIS"), Map.entry("state", "DEPARTAMENTO"),
            Map.entry("city", "CIUDAD"), Map.entry("zone", "ZONA"), Map.entry("address", "DIRECCION"),
            Map.entry("agent_id", "AGENTE"), Map.entry("result", "RESULTADOREG"), Map.entry("date", "FECHAFINREG"),
            Map.entry("calls", "LLAMADAS"), Map.entry("conn_id", "IDCALL"), Map.entry("cod_act", "COD01"),
            Map.entry("cod_act_2", "COD02"), Map.entry("comments", "COMENTARIOSACUMULADOS"),
            Map.entry("recall", "DATE_RECALL"), Map.entry("recall_count", "COUNT_RECALL"));

    /** Respaldo: código de actividad -> descripción (archivo codigos-actividad.csv), si Wolkvox no lo trae. */
    static final Map<String, String> CODIGOS_ACTIVIDAD = cargarCodigos();

    /** Encabezado del exporte de campañas predictivas, en su orden (siempre estas 51 columnas). */
    static final List<String> ENCABEZADO = COLUMNAS.stream().map(Map.Entry::getKey).toList();

    /**
     * Encabezado del exporte de campañas preview (46 columnas): sin EMAIL, RECALL-INFO ni los datos de
     * marcación, y con FECHAPROXIMARELLAMADA (el dato de DATE_RECALL) y RELLAMADAS (el de COUNT_RECALL).
     */
    static final List<String> ENCABEZADO_PREVIEW = List.of(
            "NOMBRE", "APELLIDO", "TIPOID", "ID", "EDAD", "SEXO", "PAIS", "DEPARTAMENTO", "CIUDAD", "ZONA", "DIRECCION",
            "OPT1", "OPT2", "OPT3", "OPT4", "OPT5", "OPT6", "OPT7", "OPT8", "OPT9", "OPT10", "OPT11", "OPT12",
            "TEL1", "TEL2", "TEL3", "TEL4", "TEL5", "TEL6", "TEL7", "TEL8", "TEL9", "TEL10", "OTROSTEL",
            "AGENTE", "RESULTADOREG", "FECHAFINREG", "LLAMADAS", "IDCALL", "FECHAPROXIMARELLAMADA",
            "COD01", "DESC1", "COD02", "DESC2", "RELLAMADAS", "COMENTARIOSACUMULADOS");

    /** Columnas de preview que llevan el dato de otra columna del formato de 51. */
    private static final Map<String, String> EQUIVALENTES_PREVIEW = Map.of(
            "FECHAPROXIMARELLAMADA", "DATE_RECALL", "RELLAMADAS", "COUNT_RECALL");

    /** Encabezado y campos de Wolkvox de cada columna, según el tipo de campaña. */
    record Formato(List<Map.Entry<String, String>> columnas, Map<String, String> nombresReales) {
        List<String> encabezado() {
            return columnas.stream().map(Map.Entry::getKey).toList();
        }
    }

    static final Formato PREDICTIVO = new Formato(COLUMNAS, NOMBRES_REALES);
    static final Formato PREVIEW = formatoPreview();

    private static Formato formatoPreview() {
        Map<String, String> campoPorColumna = new HashMap<>();
        COLUMNAS.forEach(e -> campoPorColumna.put(e.getKey(), e.getValue()));
        List<Map.Entry<String, String>> columnas = new ArrayList<>();
        Map<String, String> columnaDe = new HashMap<>(); // columna del formato de 51 -> columna de preview
        for (String titulo : ENCABEZADO_PREVIEW) {
            String origen = EQUIVALENTES_PREVIEW.getOrDefault(titulo, titulo);
            columnas.add(Map.entry(titulo, campoPorColumna.get(origen)));
            columnaDe.put(origen, titulo);
        }
        Map<String, String> reales = new HashMap<>();
        NOMBRES_REALES.forEach((campo, columna) -> {
            if (columnaDe.containsKey(columna)) {
                reales.put(campo, columnaDe.get(columna));
            }
        });
        return new Formato(List.copyOf(columnas), Map.copyOf(reales));
    }

    public static Formato formato(com.covinoc.wolkvox.campanas.TipoCampana tipo) {
        return tipo == com.covinoc.wolkvox.campanas.TipoCampana.PREVIEW ? PREVIEW : PREDICTIVO;
    }

    private ConversionExporte() {
    }

    private static Map<String, String> cargarCodigos() {
        Map<String, String> codigos = new HashMap<>();
        try (var in = ConversionExporte.class.getResourceAsStream("/codigos-actividad.csv")) {
            if (in == null) {
                LOG.warn("No se encontró codigos-actividad.csv: DESC1 y DESC2 saldrán vacías.");
                return Map.of();
            }
            for (String linea : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                String l = linea.strip();
                int sep = l.indexOf(';');
                if (l.isEmpty() || l.startsWith("#") || sep <= 0) {
                    continue;
                }
                codigos.put(l.substring(0, sep).strip(), l.substring(sep + 1).strip());
            }
        } catch (IOException e) {
            LOG.warnf("No se pudo leer codigos-actividad.csv (%s): DESC1 y DESC2 saldrán vacías.", e.getMessage());
        }
        return Map.copyOf(codigos);
    }

    /** Si el registro no trae la descripción, se completa con los códigos de actividad. */
    private static void completarDescripcion(Map<Integer, String> valores, List<String> encabezado, String columnaCodigo,
                                             String columnaDescripcion, CodigosActividad codigos, int grupo) {
        int desc = encabezado.indexOf(columnaDescripcion);
        String codigo = valores.get(encabezado.indexOf(columnaCodigo));
        if (codigo != null && !codigo.isBlank() && (valores.get(desc) == null || valores.get(desc).isBlank())) {
            String d = codigos.descripcion(codigo, grupo);
            if (d != null) {
                valores.put(desc, d);
            }
        }
    }

    /** Clave para comparar nombres de columna sin importar mayúsculas, tildes, guiones ni espacios. */
    static String clave(String nombre) {
        return Textos.normalizar(nombre).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /**
     * Columnas del Excel: exactamente las 51 del encabezado, en su orden. Cada campo del JSON va en su
     * columna según {@link #COLUMNAS}; los que no estén ahí no se escriben (solo se anota su nombre en el log).
     */
    record Distribucion(List<String> titulos, Map<String, Integer> indicePorCampo) {
    }

    static Distribucion distribuir(Iterable<String> camposJson) {
        return distribuir(camposJson, PREDICTIVO);
    }

    static Distribucion distribuir(Iterable<String> camposJson, Formato formato) {
        List<String> titulos = formato.encabezado();
        List<Map.Entry<String, String>> cols = formato.columnas();
        // Cada columna se reconoce por el nombre del campo de Wolkvox o por su propio nombre
        Map<String, Integer> porClave = new HashMap<>();
        for (int i = 0; i < cols.size(); i++) {
            porClave.put(clave(cols.get(i).getValue()), i);
            porClave.putIfAbsent(clave(cols.get(i).getKey()), i);
        }
        formato.nombresReales().forEach((campo, columna) -> porClave.put(clave(campo), titulos.indexOf(columna)));
        Map<String, Integer> indice = new HashMap<>();
        Set<Integer> usados = new HashSet<>();
        List<String> sinEncabezado = new ArrayList<>();
        for (String campo : camposJson) {
            Integer i = porClave.get(clave(campo));
            if (i != null && usados.add(i)) {
                indice.put(campo, i);
            } else {
                sinEncabezado.add(campo);
            }
        }
        if (!sinEncabezado.isEmpty() || usados.size() < titulos.size()) {
            List<String> vacios = new ArrayList<>();
            for (int i = 0; i < titulos.size(); i++) {
                if (!usados.contains(i)) {
                    vacios.add(titulos.get(i));
                }
            }
            // Solo nombres de columnas, nunca datos de clientes
            LOG.infof("Exporte: campos de Wolkvox que no están en el encabezado (no se escriben): %s; columnas del encabezado sin dato: %s",
                    sinEncabezado, vacios);
        }
        return new Distribucion(titulos, indice);
    }

    public static ResumenExporte convertir(Path json, Path xlsx) throws FuenteDatosException, IOException {
        return convertir(json, xlsx, CodigosActividad.respaldo());
    }

    /** {@code codigos}: descripciones para DESC1 y DESC2 (las de Wolkvox, con el archivo de respaldo). */
    public static ResumenExporte convertir(Path json, Path xlsx, CodigosActividad codigos) throws FuenteDatosException, IOException {
        return convertir(json, xlsx, codigos, PREDICTIVO);
    }

    /** {@code formato}: encabezado según el tipo de campaña (preview 46 columnas, predictive 51). */
    public static ResumenExporte convertir(Path json, Path xlsx, CodigosActividad codigos, Formato formato)
            throws FuenteDatosException, IOException {
        Encabezado encabezado = leerEncabezado(json);
        int escritos = escribirExcel(json, xlsx, distribuir(encabezado.columnas.keySet(), formato), encabezado.campoRegistros, codigos);
        return new ResumenExporte(escritos, encabezado.total);
    }

    private static final class Encabezado {
        final LinkedHashMap<String, Integer> columnas = new LinkedHashMap<>();
        Integer total;
        String code;
        String mensaje;
        boolean conRegistros;
        /** Solo los nombres de los campos de primer nivel (nunca datos de clientes), para el log. */
        final LinkedHashSet<String> campos = new LinkedHashSet<>();
        String tipoRecords;
        /** Campo que trae la lista: "data" en los servidores reales, "records" según la documentación. */
        String campoRegistros;
    }

    private static Encabezado leerEncabezado(Path json) throws FuenteDatosException, IOException {
        Encabezado e = new Encabezado();
        try (JsonParser p = JSON.getFactory().createParser(json.toFile())) {
            JsonToken primero = p.nextToken();
            if (primero != JsonToken.START_OBJECT) {
                LOG.warnf("La respuesta de Wolkvox no es un objeto JSON (empieza con %s, %d bytes). Inicio: %s",
                        primero, Files.size(json), inicio(json));
                throw new FuenteDatosException("Wolkvox no respondió con datos de exporte. Inténtalo de nuevo en unos minutos.");
            }
            while (p.nextToken() == JsonToken.FIELD_NAME) {
                String campo = p.currentName();
                JsonToken valor = p.nextToken();
                e.campos.add(campo);
                switch (campo) {
                    case "records", "data" -> {
                        e.tipoRecords = campo + "=" + valor;
                        if (valor == JsonToken.START_ARRAY && e.campoRegistros == null) {
                            e.campoRegistros = campo;
                            e.conRegistros = true;
                            while (p.nextToken() == JsonToken.START_OBJECT) {
                                while (p.nextToken() == JsonToken.FIELD_NAME) {
                                    e.columnas.putIfAbsent(p.currentName(), e.columnas.size());
                                    p.nextToken();
                                    p.skipChildren();
                                }
                            }
                        } else {
                            p.skipChildren();
                        }
                    }
                    case "total_records" -> e.total = entero(p.getValueAsString());
                    case "code" -> e.code = p.getValueAsString();
                    case "msg" -> {
                        String t = p.getValueAsString();
                        if (t != null && !t.isBlank()) {
                            e.mensaje = e.mensaje == null ? t : e.mensaje + " · " + t;
                            // El total viene en el mensaje: "2760 records were found"
                            Matcher m = TOTAL_EN_MENSAJE.matcher(t);
                            if (e.total == null && m.find()) {
                                e.total = entero(m.group(1));
                            }
                        }
                    }
                    case "error" -> {
                        String t = p.getValueAsString();
                        if (t != null && !t.isBlank()) {
                            e.mensaje = e.mensaje == null ? t : e.mensaje + " · " + t;
                        }
                    }
                    default -> p.skipChildren();
                }
            }
        } catch (JsonProcessingException ex) {
            LOG.warnf("La respuesta de Wolkvox no es JSON válido (%d bytes): %s. Inicio: %s",
                    Files.size(json), ex.getOriginalMessage(), inicio(json));
            throw new FuenteDatosException("Wolkvox respondió algo que no es un exporte válido. Inténtalo de nuevo en unos minutos.", ex);
        }
        if (!e.conRegistros) {
            LOG.warnf("La respuesta de Wolkvox no trae la lista de registros ('data' o 'records'). Campos recibidos: %s; records=%s; code=%s; mensaje=%s",
                    e.campos, e.tipoRecords == null ? "no viene" : e.tipoRecords, e.code, Textos.recortar(e.mensaje, 300));
            throw new FuenteDatosException("Wolkvox no entregó registros" + (e.code == null ? "" : " (código " + e.code + ")")
                    + (e.mensaje == null ? "." : ": " + Textos.recortar(e.mensaje, 200)));
        }
        return e;
    }

    private static int escribirExcel(Path json, Path xlsx, Distribucion columnas, String campoRegistros,
                                     CodigosActividad codigos) throws IOException {
        SXSSFWorkbook libro = new SXSSFWorkbook(200);
        libro.setCompressTempFiles(true);
        int filas = 0;
        try (JsonParser p = JSON.getFactory().createParser(json.toFile());
             OutputStream out = Files.newOutputStream(xlsx)) {
            Sheet hoja = libro.createSheet("Registros");
            CellStyle negrita = libro.createCellStyle();
            Font fuente = libro.createFont();
            fuente.setBold(true);
            negrita.setFont(fuente);
            Row titulo = hoja.createRow(0);
            for (int i = 0; i < columnas.titulos().size(); i++) {
                Cell c = titulo.createCell(i);
                c.setCellValue(columnas.titulos().get(i));
                c.setCellStyle(negrita);
            }
            hoja.createFreezePane(0, 1);

            p.nextToken();
            while (p.nextToken() == JsonToken.FIELD_NAME) {
                String campo = p.currentName();
                JsonToken valor = p.nextToken();
                if (!campo.equals(campoRegistros) || valor != JsonToken.START_ARRAY) {
                    p.skipChildren();
                    continue;
                }
                while (p.nextToken() == JsonToken.START_OBJECT) {
                    Row fila = hoja.createRow(++filas);
                    Map<Integer, String> valores = new HashMap<>();
                    while (p.nextToken() == JsonToken.FIELD_NAME) {
                        Integer indice = columnas.indicePorCampo().get(p.currentName());
                        p.nextToken();
                        if (indice == null) {
                            p.skipChildren();
                        } else {
                            valores.put(indice, texto(p));
                        }
                    }
                    completarDescripcion(valores, columnas.titulos(), "COD01", "DESC1", codigos, 1);
                    completarDescripcion(valores, columnas.titulos(), "COD02", "DESC2", codigos, 2);
                    for (int c = 0; c < columnas.titulos().size(); c++) {
                        fila.createCell(c).setCellValue(valores.getOrDefault(c, ""));
                    }
                }
            }
            libro.write(out);
        } finally {
            libro.dispose();
            libro.close();
        }
        return filas;
    }

    private static String texto(JsonParser p) throws IOException {
        return switch (p.currentToken()) {
            case VALUE_NULL -> "";
            case START_OBJECT, START_ARRAY -> JSON.readTree(p).toString();
            default -> p.getText();
        };
    }

    private static Integer entero(String texto) {
        if (texto == null || texto.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(texto.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }


    /**
     * Los primeros caracteres de una respuesta que NO es un exporte (por ejemplo una página de error
     * de un proxy), para el log. Solo se usa cuando no se pudo leer como exporte.
     */
    private static String inicio(Path json) {
        try (Reader r = Files.newBufferedReader(json, StandardCharsets.UTF_8)) {
            char[] b = new char[300];
            int n = r.read(b);
            return n <= 0 ? "(vacía)" : new String(b, 0, n).replaceAll("\\s+", " ");
        } catch (IOException | RuntimeException ex) {
            return "(no se pudo leer: " + ex.getClass().getSimpleName() + ")";
        }
    }
}
