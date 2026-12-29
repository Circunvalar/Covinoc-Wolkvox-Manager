package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.persistencia.FilaBitacora;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Excel de la bitácora, lectura de la manual y consolidado. Datos inventados. */
class ExcelBitacoraTest {

    @TempDir
    Path carpeta;

    private static FilaBitacora fila(String lista, String horaFinal, Integer gestionado, String descarga) {
        FilaBitacora f = new FilaBitacora();
        f.fecha = LocalDate.of(2026, 12, 29);
        f.campaignId = "7001";
        f.nombreCampana = "CAMPANA PRUEBA";
        f.nombreLista = lista;
        f.horaInicio = "10:00";
        f.horaFinal = horaFinal;
        f.registrosCargados = 200;
        f.totalGestionado = gestionado;
        f.estrategiaMarcacion = "BLASTER";
        f.descargaInforme = descarga;
        f.troncal = "94";
        f.remarcaciones = 2;
        return f;
    }

    @Test
    void filaDeLaAppEnElOrdenDelEncabezado() {
        FilaExcel e = FilaExcel.desdeApp(fila("LISTA_A", "17:00", 50, "OK"), "Sin novedad", LocalDateTime.of(2026, 12, 29, 18, 0));
        assertEquals(List.of("29/12/2026", "10:AM", "5:PM", "7001", "LISTA_A", "CAMPANA PRUEBA", "NUEVA", "", "200", "50",
                "BLASTER", "25%", "OK", "94", "Sin novedad", "2"), e.valores());
    }

    @Test
    void descargaPendienteTrasLaHoraFinal() {
        FilaBitacora f = fila("L", "17:30", null, null);
        assertEquals("", FilaExcel.desdeApp(f, "", LocalDateTime.of(2026, 12, 29, 17, 0)).valores().get(12));
        FilaExcel tarde = FilaExcel.desdeApp(f, "", LocalDateTime.of(2026, 12, 29, 17, 31));
        assertEquals("PDT", tarde.valores().get(12));
        assertEquals("5:30PM", tarde.valores().get(2));
        assertEquals("", tarde.valores().get(11), "sin gestionado no hay %");
    }

    @Test
    void escribeYReleeElEncabezadoExacto() throws Exception {
        Path destino = carpeta.resolve("Bitacora-app.xlsx");
        ExcelBitacora.escribir(List.of(FilaExcel.desdeApp(fila("LISTA_A", "17:00", 50, "OK"), "", LocalDateTime.of(2026, 12, 29, 18, 0))),
                destino);
        List<FilaExcel> leidas = BitacoraManual.leer(destino);
        assertEquals(1, leidas.size());
        assertEquals("LISTA_A", leidas.get(0).valores().get(4));
        assertEquals("25%", leidas.get(0).valores().get(11));
        try (XSSFWorkbook libro = new XSSFWorkbook(Files.newInputStream(destino))) {
            Row cab = libro.getSheetAt(0).getRow(0);
            for (int i = 0; i < FilaExcel.ENCABEZADO.size(); i++) {
                assertEquals(FilaExcel.ENCABEZADO.get(i), cab.getCell(i).getStringCellValue());
            }
            assertEquals(1, libro.getSheetAt(0).getTables().size(), "tabla con filtros");
        }
    }

    /** Bitácora manual con filas en blanco, encabezado con espacios y fecha como número de Excel. */
    @Test
    void leeLaManualAunqueVengaDesordenada() throws Exception {
        Path manual = carpeta.resolve("manual.xlsx");
        try (XSSFWorkbook libro = new XSSFWorkbook(); OutputStream out = Files.newOutputStream(manual)) {
            Sheet h = libro.createSheet("BITACORA");
            Row titulo = h.createRow(0);
            titulo.createCell(0).setCellValue("Bitácora de marcación");
            Row cab = h.createRow(2);
            List<String> enc = List.of(" FECHA ", "HORA INICIO", "HORA FINAL", "ID_CAMPAÑA", "NOMBRE DE LISTA", "CAMPAÑA",
                    "ESTRATEGIA", "JEFE", "REGISTROS CARGADOS", "TOTAL GESTIONADO", "ESTRATEGIA MARCACION", "% GESTIÓN",
                    "DESCARGA INFORME", "TRONCAL", "OBSERVACION");
            for (int i = 0; i < enc.size(); i++) {
                cab.createCell(i).setCellValue(enc.get(i));
            }
            CreationHelper ayuda = libro.getCreationHelper();
            CellStyle fecha = libro.createCellStyle();
            fecha.setDataFormat(ayuda.createDataFormat().getFormat("dd/mm/yyyy"));
            Row r = h.createRow(4); // fila 3 en blanco
            r.createCell(0).setCellValue(LocalDate.of(2026, 12, 3));
            r.getCell(0).setCellStyle(fecha);
            r.createCell(1).setCellValue("10:AM");
            r.createCell(3).setCellValue(7002);
            r.createCell(4).setCellValue("LISTA_MANUAL");
            r.createCell(8).setCellValue(4737);
            h.createRow(6).createCell(2).setCellValue(" ");
            libro.write(out);
        }
        List<FilaExcel> filas = BitacoraManual.leer(manual);
        assertEquals(1, filas.size(), "las filas en blanco no cuentan");
        List<String> v = filas.get(0).valores();
        assertEquals("03/12/2026", v.get(0));
        assertEquals("7002", v.get(3));
        assertEquals("LISTA_MANUAL", v.get(4));
        assertEquals("4737", v.get(8));
        assertEquals("", v.get(15), "REMARCACIONES no existe en la manual: vacía");
        assertEquals(16, v.size());
    }

    @Test
    void consolidadoSinRepetidosYOrdenado() {
        FilaExcel manualRepetida = new FilaExcel(List.of("29/12/2026", "10:AM", "5:PM", "7001", "lista_a", "X", "NUEVA", "", "199",
                "", "", "", "PDT", "94", "a mano", ""));
        FilaExcel manualVieja = new FilaExcel(List.of("03/12/2026", "8:AM", "5:PM", "7002", "OTRA", "Y", "NUEVA", "", "10",
                "", "", "", "OK", "94", "", ""));
        FilaExcel app = FilaExcel.desdeApp(fila("LISTA_A", "17:00", 50, "OK"), "", LocalDateTime.of(2026, 12, 29, 18, 0));
        List<FilaExcel> c = EscritorBitacora.consolidar(List.of(manualRepetida, manualVieja), List.of(app));
        assertEquals(2, c.size(), "la repetida queda solo como la de la app");
        assertEquals("OTRA", c.get(0).valores().get(4), "primero la fecha más vieja");
        assertEquals("200", c.get(1).valores().get(8), "gana la fila de la app");
        assertTrue(c.get(1).valores().get(14).isEmpty());
    }
}
