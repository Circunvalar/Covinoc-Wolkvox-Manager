package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Convierte la respuesta de campaign.php?api=campaign_15 (guardada en un archivo temporal) en un
 * Excel, sin cargar todo en memoria: una primera lectura junta las columnas (en el orden en que
 * aparecen, agregando las que traiga solo algún registro) y una segunda escribe las filas.
 * Todos los valores se escriben como texto para no perder ceros a la izquierda (documentos, teléfonos).
 */
public final class ConversionExporte {

    private static final ObjectMapper JSON = new ObjectMapper();

    private ConversionExporte() {
    }

    public static ResumenExporte convertir(Path json, Path xlsx) throws FuenteDatosException, IOException {
        Encabezado encabezado = leerEncabezado(json);
        int escritos = escribirExcel(json, xlsx, encabezado.columnas);
        return new ResumenExporte(escritos, encabezado.total);
    }

    private static final class Encabezado {
        final LinkedHashMap<String, Integer> columnas = new LinkedHashMap<>();
        Integer total;
        String code;
        String mensaje;
        boolean conRegistros;
    }

    private static Encabezado leerEncabezado(Path json) throws FuenteDatosException, IOException {
        Encabezado e = new Encabezado();
        try (JsonParser p = JSON.getFactory().createParser(json.toFile())) {
            if (p.nextToken() != JsonToken.START_OBJECT) {
                throw new FuenteDatosException("Wolkvox no respondió con datos de exporte. Inténtalo de nuevo en unos minutos.");
            }
            while (p.nextToken() == JsonToken.FIELD_NAME) {
                String campo = p.currentName();
                JsonToken valor = p.nextToken();
                switch (campo) {
                    case "records" -> {
                        if (valor == JsonToken.START_ARRAY) {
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
                    case "msg", "error" -> {
                        String t = p.getValueAsString();
                        if (t != null && !t.isBlank()) {
                            e.mensaje = e.mensaje == null ? t : e.mensaje + " · " + t;
                        }
                    }
                    default -> p.skipChildren();
                }
            }
        } catch (JsonProcessingException ex) {
            throw new FuenteDatosException("Wolkvox respondió algo que no es un exporte válido. Inténtalo de nuevo en unos minutos.", ex);
        }
        if (!e.conRegistros) {
            throw new FuenteDatosException("Wolkvox no entregó registros" + (e.code == null ? "" : " (código " + e.code + ")")
                    + (e.mensaje == null ? "." : ": " + Textos.recortar(e.mensaje, 200)));
        }
        return e;
    }

    private static int escribirExcel(Path json, Path xlsx, Map<String, Integer> columnas) throws IOException {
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
            columnas.forEach((nombre, indice) -> {
                Cell c = titulo.createCell(indice);
                c.setCellValue(nombre);
                c.setCellStyle(negrita);
            });
            hoja.createFreezePane(0, 1);

            p.nextToken();
            while (p.nextToken() == JsonToken.FIELD_NAME) {
                String campo = p.currentName();
                JsonToken valor = p.nextToken();
                if (!"records".equals(campo) || valor != JsonToken.START_ARRAY) {
                    p.skipChildren();
                    continue;
                }
                while (p.nextToken() == JsonToken.START_OBJECT) {
                    Row fila = hoja.createRow(++filas);
                    Map<Integer, String> valores = new HashMap<>();
                    while (p.nextToken() == JsonToken.FIELD_NAME) {
                        int indice = columnas.get(p.currentName());
                        p.nextToken();
                        valores.put(indice, texto(p));
                    }
                    for (int c = 0; c < columnas.size(); c++) {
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

}
