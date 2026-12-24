package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.error.FuenteDatosException;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** RF-EXP-03, RF-EXP-08 a RF-EXP-10: del JSON de campaign_15 a un Excel. */
class ConversionExporteTest {

    @TempDir
    Path carpeta;

    private Path json(String contenido) throws Exception {
        Path p = carpeta.resolve("exporte.json");
        Files.writeString(p, contenido, StandardCharsets.UTF_8);
        return p;
    }

    private static List<List<String>> leer(Path xlsx) throws Exception {
        List<List<String>> filas = new ArrayList<>();
        try (InputStream in = Files.newInputStream(xlsx); XSSFWorkbook libro = new XSSFWorkbook(in)) {
            Sheet hoja = libro.getSheetAt(0);
            for (Row r : hoja) {
                List<String> fila = new ArrayList<>();
                for (int c = 0; c < r.getLastCellNum(); c++) {
                    var celda = r.getCell(c);
                    if (celda != null) {
                        assertEquals(CellType.STRING, celda.getCellType(), "todo va como texto para no perder ceros");
                    }
                    fila.add(celda == null ? "" : celda.getStringCellValue());
                }
                filas.add(fila);
            }
        }
        return filas;
    }

    /** Así responde el servidor real (wv0015): los registros en "data" y el total en "msg". */
    @Test
    void respuestaRealConDataYTotalEnElMensaje() throws Exception {
        Path origen = json("""
                {"code":200,"error":null,"msg":"3 records were found","data":[
                  {"nombre_cliente":"Ana","id_cliente":"00123"},
                  {"nombre_cliente":"Luis","id_cliente":"045"},
                  {"nombre_cliente":"Eva","id_cliente":"7","tel1":"300"}]}""");
        Path xlsx = carpeta.resolve("real.xlsx");

        ResumenExporte r = ConversionExporte.convertir(origen, xlsx);

        assertEquals(3, r.registros());
        assertEquals(3, r.totalWolkvox());
        assertFalse(r.posiblementeIncompleto());
        assertEquals(ConversionExporte.ENCABEZADO, leer(xlsx).get(0));
        List<String> eva = leer(xlsx).get(3);
        assertEquals("Eva", eva.get(0));
        assertEquals("7", eva.get(3));
        assertEquals("300", eva.get(ConversionExporte.ENCABEZADO.indexOf("TEL1")));
    }

    /** Los 51 campos con los nombres y el orden de la documentación oficial de campaign_15. */
    private static final List<String> CAMPOS_WOLKVOX = List.of(
            "nombre_cliente", "apellido_cliente", "tipo_doc", "id_cliente", "edad", "sexo", "pais", "departamento", "ciudad",
            "zona", "direccion", "opt1", "opt2", "opt3", "opt4", "opt5", "opt6", "opt7", "opt8", "opt9", "opt10", "opt11",
            "opt12", "tel1", "tel2", "tel3", "tel4", "tel5", "tel6", "tel7", "tel8", "tel9", "tel10", "tel_extra", "id_agent",
            "resultado", "fecha", "llamadas", "id_call", "cod_rslt1", "description_cod1", "cod_rslt2", "description_cod2",
            "comentarios", "rellamada", "rellamada_count", "email", "rellamada_tel", "last_dial_tele", "history_dial_tel",
            "rellamada_info");

    @Test
    void los51CamposDeWolkvoxQuedanEnSuColumnaYEnElOrdenDelEncabezado() throws Exception {
        StringBuilder registro = new StringBuilder("{");
        for (String campo : CAMPOS_WOLKVOX) {
            registro.append(registro.length() > 1 ? "," : "").append('"').append(campo).append("\":\"v-").append(campo).append('"');
        }
        registro.append('}');
        Path xlsx = carpeta.resolve("completo.xlsx");
        ConversionExporte.convertir(json("{\"code\":\"200\",\"msg\":\"1 records were found\",\"data\":[" + registro + "]}"), xlsx);

        List<List<String>> filas = leer(xlsx);
        assertEquals(51, ConversionExporte.ENCABEZADO.size());
        assertEquals(List.of("NOMBRE", "APELLIDO", "TIPOID", "ID", "EDAD", "SEXO", "PAIS", "DEPARTAMENTO", "CIUDAD", "ZONA",
                "DIRECCION", "OPT1", "OPT2", "OPT3", "OPT4", "OPT5", "OPT6", "OPT7", "OPT8", "OPT9", "OPT10", "OPT11", "OPT12",
                "TEL1", "TEL2", "TEL3", "TEL4", "TEL5", "TEL6", "TEL7", "TEL8", "TEL9", "TEL10", "OTROSTEL", "EMAIL",
                "RECALL-INFO", "AGENTE", "RESULTADOREG", "FECHAFINREG", "LLAMADAS", "IDCALL", "COD01", "DESC1", "COD02", "DESC2",
                "COMENTARIOSACUMULADOS", "DATE_RECALL", "COUNT_RECALL", "TEL_RECALL", "LAST_DIAL_TEL", "HISTORY_TEL"), filas.get(0));
        List<String> fila = filas.get(1);
        assertEquals(51, fila.size());
        assertTrue(fila.stream().noneMatch(String::isEmpty), "ninguna columna vacía: " + fila);
        assertEquals(51, new java.util.HashSet<>(fila).size(), "cada campo en una sola columna");
        assertEquals("v-nombre_cliente", fila.get(0));
        assertEquals("v-id_cliente", fila.get(3));
        assertEquals("v-tel_extra", fila.get(33));
        assertEquals("v-email", fila.get(34));
        assertEquals("v-rellamada_info", fila.get(35));
        assertEquals("v-id_agent", fila.get(36));
        assertEquals("v-history_dial_tel", fila.get(50));
    }

    /** Nombres que manda un servidor real (tomados del log de un exporte; valores inventados). */
    @Test
    void nombresRealesEnInglesQuedanEnSuColumna() throws Exception {
        List<String> reales = List.of("customer_name", "customer_last_name", "id_type", "customer_id", "age", "gender",
                "country", "state", "city", "zone", "address", "opt1", "tel1", "email", "agent_id", "date", "calls", "conn_id",
                "recall", "result", "cod_act", "cod_act_2", "recall_count", "comments");
        StringBuilder registro = new StringBuilder("{");
        for (String campo : reales) {
            registro.append(registro.length() > 1 ? "," : "").append('"').append(campo).append("\":\"v-").append(campo).append('"');
        }
        registro.append('}');
        Path xlsx = carpeta.resolve("reales.xlsx");
        ConversionExporte.convertir(json("{\"code\":\"200\",\"msg\":\"1 records were found\",\"data\":[" + registro + "]}"), xlsx);

        List<String> encabezado = ConversionExporte.ENCABEZADO;
        List<String> fila = leer(xlsx).get(1);
        java.util.function.Function<String, String> en = col -> fila.get(encabezado.indexOf(col));
        assertEquals("v-customer_name", en.apply("NOMBRE"));
        assertEquals("v-customer_last_name", en.apply("APELLIDO"));
        assertEquals("v-id_type", en.apply("TIPOID"));
        assertEquals("v-customer_id", en.apply("ID"));
        assertEquals("v-state", en.apply("DEPARTAMENTO"));
        assertEquals("v-address", en.apply("DIRECCION"));
        assertEquals("v-agent_id", en.apply("AGENTE"));
        assertEquals("v-result", en.apply("RESULTADOREG"));
        assertEquals("v-date", en.apply("FECHAFINREG"));
        assertEquals("v-calls", en.apply("LLAMADAS"));
        assertEquals("v-conn_id", en.apply("IDCALL"));
        assertEquals("v-cod_act", en.apply("COD01"));
        assertEquals("v-cod_act_2", en.apply("COD02"));
        assertEquals("", en.apply("DESC1"), "código que no está en la tabla: sin descripción");
        assertEquals("v-comments", en.apply("COMENTARIOSACUMULADOS"));
        assertEquals("v-recall", en.apply("DATE_RECALL"));
        assertEquals("v-recall_count", en.apply("COUNT_RECALL"));
        assertEquals("v-opt1", en.apply("OPT1"));
        assertEquals("v-email", en.apply("EMAIL"));
    }

    /** Preview: 46 columnas, con FECHAPROXIMARELLAMADA y RELLAMADAS (valores inventados). */
    @Test
    void previewUsaSuEncabezadoDe46Columnas() throws Exception {
        String registro = "{\"customer_name\":\"Ana\",\"tel_extra\":\"v-otros\",\"email\":\"ana@correo.com\",\"agent_id\":\"1001\","
                + "\"conn_id\":\"v-call\",\"recall\":\"2026-12-26 09:00:00\",\"cod_act\":\"1\",\"cod_act_2\":\"11\","
                + "\"recall_count\":\"2\",\"comments\":\"v-com\",\"history_dial_tel\":\"v-hist\"}";
        Path xlsx = carpeta.resolve("preview.xlsx");
        ConversionExporte.convertir(json("{\"code\":\"200\",\"msg\":\"1 records were found\",\"data\":[" + registro + "]}"),
                xlsx, CodigosActividad.respaldo(), ConversionExporte.PREVIEW);
        List<List<String>> filas = leer(xlsx);
        assertEquals(ConversionExporte.ENCABEZADO_PREVIEW, filas.get(0));
        assertEquals(46, filas.get(0).size());
        List<String> enc = filas.get(0);
        List<String> fila = filas.get(1);
        assertEquals("OTROSTEL", enc.get(33));
        assertEquals("AGENTE", enc.get(34), "sin EMAIL ni RECALL-INFO");
        assertEquals("v-otros", fila.get(33));
        assertEquals("1001", fila.get(34));
        assertEquals("v-call", fila.get(enc.indexOf("IDCALL")));
        assertEquals("2026-12-26 09:00:00", fila.get(enc.indexOf("FECHAPROXIMARELLAMADA")));
        assertEquals("Fallecido", fila.get(enc.indexOf("DESC1")));
        assertEquals("Paz_y_salvo", fila.get(enc.indexOf("DESC2")));
        assertEquals("2", fila.get(enc.indexOf("RELLAMADAS")));
        assertEquals("v-com", fila.get(45));
        assertTrue(fila.stream().noneMatch(v -> v.contains("@") || v.equals("v-hist")), "lo que no va en preview no se escribe");
    }

    @Test
    void preview_conNombresDeLaDocumentacion() throws Exception {
        String registro = "{\"nombre_cliente\":\"Luis\",\"rellamada\":\"2026-12-27\",\"rellamada_count\":\"4\"}";
        Path xlsx = carpeta.resolve("preview2.xlsx");
        ConversionExporte.convertir(json("{\"code\":\"200\",\"msg\":\"1 records were found\",\"data\":[" + registro + "]}"),
                xlsx, CodigosActividad.respaldo(), ConversionExporte.PREVIEW);
        List<List<String>> filas = leer(xlsx);
        assertEquals("2026-12-27", filas.get(1).get(filas.get(0).indexOf("FECHAPROXIMARELLAMADA")));
        assertEquals("4", filas.get(1).get(filas.get(0).indexOf("RELLAMADAS")));
    }

    @Test
    void laDescripcionSaleDeLaTablaDeCodigosDeActividad() throws Exception {
        Path xlsx = carpeta.resolve("codigos.xlsx");
        ConversionExporte.convertir(json("""
                {"code":"200","msg":"2 records were found","data":[
                  {"customer_name":"Ana","cod_act":"116","cod_act_2":"PR"},
                  {"customer_name":"Luis","cod_act":"999999","cod_act_2":""}]}"""), xlsx);
        List<String> encabezado = ConversionExporte.ENCABEZADO;
        List<List<String>> filas = leer(xlsx);
        assertEquals("116", filas.get(1).get(encabezado.indexOf("COD01")));
        assertEquals("Promesa_acuerdo_de_pago", filas.get(1).get(encabezado.indexOf("DESC1")));
        assertEquals("Prueba", filas.get(1).get(encabezado.indexOf("DESC2")));
        assertEquals("", filas.get(2).get(encabezado.indexOf("DESC1")), "código desconocido: vacío");
        assertEquals(39, ConversionExporte.CODIGOS_ACTIVIDAD.size());
    }

    @Test
    void totalDelMensajeMayorQueLoRecibidoEsIncompleto() throws Exception {
        ResumenExporte r = ConversionExporte.convertir(json("""
                {"code":200,"msg":"5 records were found","data":[{"a":"1"},{"a":"2"}]}"""), carpeta.resolve("m.xlsx"));
        assertEquals(2, r.registros());
        assertEquals(5, r.totalWolkvox());
        assertTrue(r.posiblementeIncompleto());
    }

    @Test
    void encabezadoDeWolkvoxYUnaFilaPorRegistro() throws Exception {
        Path origen = json("""
                {"code":"200","total_records":"2","campaign_id":"1021","records":[
                  {"tel1":"3001234567","id_cliente":"00123","nombre_cliente":"Ana","rellamada_info":"r","opt1":""},
                  {"tel1":null,"id_cliente":"045","nombre_cliente":"Luis","rellamada_info":"","opt1":"x","nuevo":7}]}""");
        Path xlsx = carpeta.resolve("salida.xlsx");

        ResumenExporte r = ConversionExporte.convertir(origen, xlsx);

        assertEquals(2, r.registros());
        assertEquals(2, r.totalWolkvox());
        assertFalse(r.posiblementeIncompleto());
        List<List<String>> filas = leer(xlsx);
        List<String> titulos = ConversionExporte.ENCABEZADO;
        assertEquals(titulos, filas.get(0), "exactamente el encabezado de Wolkvox");
        assertEquals(51, filas.get(2).size(), "lo que no está en el encabezado no se escribe");
        int tel1 = titulos.indexOf("TEL1");
        int recall = titulos.indexOf("RECALL-INFO");
        int opt1 = titulos.indexOf("OPT1");
        assertEquals("Ana", filas.get(1).get(0));
        assertEquals("00123", filas.get(1).get(3));
        assertEquals("3001234567", filas.get(1).get(tel1));
        assertEquals("r", filas.get(1).get(recall));
        assertEquals("", filas.get(1).get(1), "columna del encabezado que Wolkvox no trajo");
        assertEquals("", filas.get(2).get(tel1));
        assertEquals("x", filas.get(2).get(opt1));
        assertFalse(filas.get(2).contains("7"));
    }

    @Test
    void avisaSiElTotalNoCoincide() throws Exception {
        Path origen = json("""
                {"code":"200","total_records":"5","records":[{"a":"1"},{"a":"2"}]}""");
        ResumenExporte r = ConversionExporte.convertir(origen, carpeta.resolve("s.xlsx"));
        assertEquals(2, r.registros());
        assertEquals(5, r.totalWolkvox());
        assertTrue(r.posiblementeIncompleto());
    }

    @Test
    void avisaSiLlegaAlTopeDeWolkvox() {
        assertTrue(new ResumenExporte(60_000, 60_000).posiblementeIncompleto());
        assertFalse(new ResumenExporte(59_999, 59_999).posiblementeIncompleto());
        assertFalse(new ResumenExporte(3, null).posiblementeIncompleto());
    }

    @Test
    void sinRegistrosDejaSoloElArchivoVacioConAviso() throws Exception {
        Path origen = json("""
                {"code":"200","total_records":"0","campaign_id":"1021","records":[]}""");
        Path xlsx = carpeta.resolve("s.xlsx");
        ResumenExporte r = ConversionExporte.convertir(origen, xlsx);
        assertEquals(0, r.registros());
        assertTrue(Files.size(xlsx) > 0);
    }

    @Test
    void totalVacioSeTomaComoDesconocido() throws Exception {
        ResumenExporte r = ConversionExporte.convertir(json("""
                {"code":"200","total_records":"","records":[{"a":"1"}]}"""), carpeta.resolve("s.xlsx"));
        assertNull(r.totalWolkvox());
    }

    @Test
    void respuestaDeErrorDeWolkvoxNoGeneraArchivo() throws Exception {
        Path origen = json("""
                {"code":"400","error":"Bad request","msg":"Campaign not found"}""");
        FuenteDatosException e = assertThrows(FuenteDatosException.class,
                () -> ConversionExporte.convertir(origen, carpeta.resolve("s.xlsx")));
        assertTrue(e.getMessage().contains("Campaign not found"), e.getMessage());
    }

    @Test
    void respuestaQueNoEsJson() throws Exception {
        assertThrows(FuenteDatosException.class,
                () -> ConversionExporte.convertir(json("<html>error</html>"), carpeta.resolve("s.xlsx")));
    }
}
