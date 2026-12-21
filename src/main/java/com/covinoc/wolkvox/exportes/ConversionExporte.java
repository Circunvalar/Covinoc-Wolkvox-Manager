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
 * solo algún registro) y una segunda escribe las filas con el encabezado de Wolkvox ({@link #ENCABEZADO}).
 * Todos los valores se escriben como texto para no perder ceros a la izquierda (documentos, teléfonos).
 */
public final class ConversionExporte {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern TOTAL_EN_MENSAJE = Pattern.compile("(\\d+)\\s+records?\\s+(?:were|was)\\s+found", Pattern.CASE_INSENSITIVE);
    private static final Logger LOG = Logger.getLogger(ConversionExporte.class);

    /** Encabezado del archivo de exporte de Wolkvox, en su orden. */
    static final List<String> ENCABEZADO = List.of(
            "NOMBRE", "APELLIDO", "TIPOID", "ID", "EDAD", "SEXO", "PAIS", "DEPARTAMENTO", "CIUDAD", "ZONA", "DIRECCION",
            "OPT1", "OPT2", "OPT3", "OPT4", "OPT5", "OPT6", "OPT7", "OPT8", "OPT9", "OPT10", "OPT11", "OPT12",
            "TEL1", "TEL2", "TEL3", "TEL4", "TEL5", "TEL6", "TEL7", "TEL8", "TEL9", "TEL10", "OTROSTEL", "EMAIL",
            "RECALL-INFO", "AGENTE", "RESULTADOREG", "FECHAFINREG", "LLAMADAS", "IDCALL", "COD01", "DESC1", "COD02", "DESC2",
            "COMENTARIOSACUMULADOS", "DATE_RECALL", "COUNT_RECALL", "TEL_RECALL", "LAST_DIAL_TEL", "HISTORY_TEL");

    private ConversionExporte() {
    }

    /** Clave para comparar nombres de columna sin importar mayúsculas, tildes, guiones ni espacios. */
    static String clave(String nombre) {
        return Textos.normalizar(nombre).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /**
     * Columnas del Excel: exactamente el encabezado de Wolkvox. Cada campo del JSON va en la columna de
     * igual nombre; los que no estén en el encabezado no se escriben (solo se anota su nombre en el log).
     */
    record Distribucion(List<String> titulos, Map<String, Integer> indicePorCampo) {
    }

    static Distribucion distribuir(Iterable<String> camposJson) {
        List<String> titulos = ENCABEZADO;
        Map<String, Integer> porClave = new HashMap<>();
        for (int i = 0; i < ENCABEZADO.size(); i++) {
            porClave.put(clave(ENCABEZADO.get(i)), i);
        }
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
        if (!sinEncabezado.isEmpty() || usados.size() < ENCABEZADO.size()) {
            List<String> vacios = new ArrayList<>();
            for (int i = 0; i < ENCABEZADO.size(); i++) {
                if (!usados.contains(i)) {
                    vacios.add(ENCABEZADO.get(i));
                }
            }
            // Solo nombres de columnas, nunca datos de clientes
            LOG.infof("Exporte: campos de Wolkvox que no están en el encabezado (no se escriben): %s; columnas del encabezado sin dato: %s",
                    sinEncabezado, vacios);
        }
        return new Distribucion(titulos, indice);
    }

    public static ResumenExporte convertir(Path json, Path xlsx) throws FuenteDatosException, IOException {
        Encabezado encabezado = leerEncabezado(json);
        int escritos = escribirExcel(json, xlsx, distribuir(encabezado.columnas.keySet()), encabezado.campoRegistros);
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

    private static int escribirExcel(Path json, Path xlsx, Distribucion columnas, String campoRegistros) throws IOException {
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
