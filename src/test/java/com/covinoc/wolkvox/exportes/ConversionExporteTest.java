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
        assertEquals(List.of("nombre_cliente", "id_cliente", "tel1"), leer(xlsx).get(0));
        assertEquals(List.of("Eva", "7", "300"), leer(xlsx).get(3));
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
    void columnasEnElOrdenDeWolkvoxYUnaFilaPorRegistro() throws Exception {
        Path origen = json("""
                {"code":"200","total_records":"2","campaign_id":"1021","records":[
                  {"nombre_cliente":"Ana","id_cliente":"00123","tel1":"3001234567","opt1":""},
                  {"nombre_cliente":"Luis","id_cliente":"045","tel1":null,"opt1":"x","nuevo":7}]}""");
        Path xlsx = carpeta.resolve("salida.xlsx");

        ResumenExporte r = ConversionExporte.convertir(origen, xlsx);

        assertEquals(2, r.registros());
        assertEquals(2, r.totalWolkvox());
        assertFalse(r.posiblementeIncompleto());
        assertEquals(List.of(
                List.of("nombre_cliente", "id_cliente", "tel1", "opt1", "nuevo"),
                List.of("Ana", "00123", "3001234567", "", ""),
                List.of("Luis", "045", "", "x", "7")), leer(xlsx));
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
