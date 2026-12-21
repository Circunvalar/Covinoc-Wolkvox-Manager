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
                  {"nombre":"Ana","id":"00123"},
                  {"nombre":"Luis","id":"045"},
                  {"nombre":"Eva","id":"7","tel1":"300"}]}""");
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
                  {"tel1":"3001234567","ID":"00123","Nombre":"Ana","recall_info":"r","opt1":""},
                  {"tel1":null,"ID":"045","Nombre":"Luis","recall_info":"","opt1":"x","nuevo":7}]}""");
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
