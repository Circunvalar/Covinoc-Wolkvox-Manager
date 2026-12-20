package com.alertas.wolkvox.excel;

import com.alertas.wolkvox.planta.ColumnasPlanta;
import com.alertas.wolkvox.planta.FormatoPlanta;
import com.alertas.wolkvox.planta.FormatoPlanta.LecturaPlanta;
import com.alertas.wolkvox.error.PlantaException;
import com.alertas.wolkvox.error.ReglasException;
import com.alertas.wolkvox.reglas.FormatoReglas;
import com.alertas.wolkvox.reglas.FormatoReglas.FilaRegla;
import com.alertas.wolkvox.reglas.FormatoReglas.LecturaReglas;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FormatosExcelTest {

    @Test
    void reglasIdaYVueltaConservaInactivas() throws Exception {
        byte[] excel = FormatoReglas.crear(FormatoReglas.ESTADOS_POR_DEFECTO, FormatoReglas.METRICAS_POR_DEFECTO);
        LecturaReglas l = FormatoReglas.leer(excel, "reglas.xlsx");
        assertEquals(FormatoReglas.ESTADOS_POR_DEFECTO.size(), l.estados().size());
        assertEquals(new FilaRegla("Break", 900, true, "Pausa"), l.estados().get(0));
        assertEquals(false, l.metricas().get(2).activa(), "ring_time viene inactiva");
        assertTrue(l.advertencias().isEmpty(), l.advertencias().toString());
    }

    @Test
    void reglasToleranFilasMalasYAvisan() throws Exception {
        byte[] excel;
        try (Workbook libro = new XSSFWorkbook()) {
            Sheet hoja = libro.createSheet("ESTADOS");
            fila(hoja, 0, "estado", "Tiempo limite (minutos)", "activa");
            fila(hoja, 1, "Break", 15.0, "si");
            fila(hoja, 2, "Reunión", "0,5", "");
            fila(hoja, 3, "Almuerzo", "una hora", "SI");
            fila(hoja, 4, "break", 20.0, "SI");
            fila(hoja, 5, "Capacitación", 30.0, "quizás");
            excel = LibroExcel.aBytes(libro);
        }
        LecturaReglas l = FormatoReglas.leer(excel, "mis reglas.xlsx");
        assertEquals(List.of("Break", "Reunión"), l.estados().stream().map(FilaRegla::nombre).toList());
        assertEquals(30, l.estados().get(1).segundos());
        assertEquals(3, l.advertencias().size(), l.advertencias().toString());
        assertTrue(l.advertencias().get(0).contains("fila 4") && l.advertencias().get(0).contains("'una hora' no es un tiempo válido"));
        assertTrue(l.advertencias().get(1).contains("repetido"));
        assertTrue(l.advertencias().get(2).contains("escribe SI o NO"));
    }

    @Test
    void reglasSinHojaEstadosEsError() throws Exception {
        byte[] excel;
        try (Workbook libro = new XSSFWorkbook()) {
            libro.createSheet("Hoja1");
            excel = LibroExcel.aBytes(libro);
        }
        ReglasException e = assertThrows(ReglasException.class, () -> FormatoReglas.leer(excel, "x.xlsx"));
        assertTrue(e.getMessage().contains("no tiene la hoja 'Estados'"));
    }

    @Test
    void plantaConColumnasPropiasYTituloArriba() throws Exception {
        byte[] excel;
        try (Workbook libro = new XSSFWorkbook()) {
            Sheet hoja = libro.createSheet("Octubre");
            hoja.createRow(0).createCell(0).setCellValue("Planta activa octubre");
            fila(hoja, 2, "Documento", "Asesor", "Supervisor", "Mail supervisor", "Skill asesor");
            fila(hoja, 3, 1001.0, "Ana Gómez", "Laura", "laura@empresa.com", "Ventas; Retención, ventas");
            fila(hoja, 4, "1002", "Luis", "", "");
            fila(hoja, 5, "1003", "María", "Jorge", "no-es-correo");
            excel = LibroExcel.aBytes(libro);
        }
        ColumnasPlanta columnas = new ColumnasPlanta("documento", "ASESOR", "Supervisor", "Mail Supervisor", "skill asesor");
        LecturaPlanta l = FormatoPlanta.leer(excel, "cap.xlsx", columnas, Optional.of("octubre"));

        assertEquals(2, l.asignaciones().size());
        assertEquals("1001", l.asignaciones().get(0).idAgente(), "ID numérico de Excel sin decimales");
        assertEquals("laura@empresa.com", l.asignaciones().get(0).coordinador().correo());
        assertEquals("", l.asignaciones().get(1).coordinador().correo(), "correo inválido se descarta");
        assertEquals(List.of("Ventas", "Retención"), l.asignaciones().get(0).skills(), "skills sin repetidos");
        assertEquals(List.of(), l.asignaciones().get(1).skills());
        assertEquals(2, l.advertencias().size(), l.advertencias().toString());
    }

    @Test
    void plantaSinColumnaObligatoriaDiceCual() throws Exception {
        byte[] excel;
        try (Workbook libro = new XSSFWorkbook()) {
            fila(libro.createSheet(), 0, "ID Agente", "Nombre");
            excel = LibroExcel.aBytes(libro);
        }
        PlantaException e = assertThrows(PlantaException.class,
                () -> FormatoPlanta.leer(excel, "cap.xlsx", ColumnasPlanta.POR_DEFECTO, Optional.empty()));
        assertTrue(e.getMessage().contains("faltan las columnas [Coordinador]"), e.getMessage());
    }

    @Test
    void archivoQueNoEsExcel() {
        assertThrows(PlantaException.class, () -> FormatoPlanta.leer("hola".getBytes(), "cap.xlsx",
                ColumnasPlanta.POR_DEFECTO, Optional.empty()));
    }

    private static void fila(Sheet hoja, int r, Object... valores) {
        Row fila = hoja.createRow(r);
        for (int i = 0; i < valores.length; i++) {
            if (valores[i] instanceof Double d) {
                fila.createCell(i).setCellValue(d);
            } else {
                fila.createCell(i).setCellValue(String.valueOf(valores[i]));
            }
        }
    }
}
