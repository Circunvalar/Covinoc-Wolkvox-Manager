package com.covinoc.wolkvox.bitacora;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTTableStyleInfo;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Escribe la bitácora (de la app o consolidada) como una tabla de Excel con filtros. */
public final class ExcelBitacora {

    private static final Set<Integer> NUMERICAS = Set.of(FilaExcel.ID, FilaExcel.REGISTROS, FilaExcel.GESTIONADO, FilaExcel.REMARCACIONES);
    private static final int[] ANCHOS = {12, 11, 11, 12, 40, 30, 12, 10, 12, 12, 14, 10, 12, 10, 40, 14};

    private ExcelBitacora() {
    }

    public static void escribir(List<FilaExcel> filas, Path destino) throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook()) {
            XSSFSheet hoja = libro.createSheet("BITACORA");
            CellStyle titulo = libro.createCellStyle();
            Font negrita = libro.createFont();
            negrita.setBold(true);
            negrita.setColor(org.apache.poi.ss.usermodel.IndexedColors.WHITE.getIndex());
            titulo.setFont(negrita);
            titulo.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 0x1F, (byte) 0x4E, (byte) 0x78}));
            titulo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            titulo.setBorderBottom(BorderStyle.THIN);
            titulo.setWrapText(true);
            CellStyle fecha = libro.createCellStyle();
            fecha.setDataFormat(libro.createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle porcentaje = libro.createCellStyle();
            porcentaje.setDataFormat(libro.createDataFormat().getFormat("0%"));

            Row cab = hoja.createRow(0);
            for (int i = 0; i < FilaExcel.ENCABEZADO.size(); i++) {
                Cell c = cab.createCell(i);
                c.setCellValue(FilaExcel.ENCABEZADO.get(i));
                c.setCellStyle(titulo);
                hoja.setColumnWidth(i, ANCHOS[i] * 256);
            }
            int r = 1;
            for (FilaExcel f : filas) {
                Row row = hoja.createRow(r++);
                for (int i = 0; i < FilaExcel.ENCABEZADO.size(); i++) {
                    escribirCelda(row.createCell(i), i, f.valores().get(i), fecha, porcentaje);
                }
            }
            if (filas.isEmpty()) {
                hoja.createRow(r++);
            }
            XSSFTable tabla = hoja.createTable(new AreaReference(new CellReference(0, 0),
                    new CellReference(r - 1, FilaExcel.ENCABEZADO.size() - 1), SpreadsheetVersion.EXCEL2007));
            tabla.setName("Bitacora");
            tabla.setDisplayName("Bitacora");
            CTTableStyleInfo estilo = tabla.getCTTable().isSetTableStyleInfo()
                    ? tabla.getCTTable().getTableStyleInfo() : tabla.getCTTable().addNewTableStyleInfo();
            estilo.setName("TableStyleMedium2");
            estilo.setShowRowStripes(true);
            if (!tabla.getCTTable().isSetAutoFilter()) {
                tabla.getCTTable().addNewAutoFilter().setRef(tabla.getArea().formatAsString());
            }
            hoja.createFreezePane(0, 1);
            try (OutputStream out = Files.newOutputStream(destino)) {
                libro.write(out);
            }
        }
    }

    private static void escribirCelda(Cell c, int columna, String valor, CellStyle fecha, CellStyle porcentaje) {
        if (valor.isEmpty()) {
            c.setBlank();
            return;
        }
        if (columna == FilaExcel.FECHA) {
            try {
                c.setCellValue(LocalDate.parse(valor, FilaExcel.DIA));
                c.setCellStyle(fecha);
                return;
            } catch (RuntimeException ignored) {
                // texto tal cual
            }
        }
        if (columna == FilaExcel.PORCENTAJE && valor.matches("\\d+(?:[.,]\\d+)?%")) {
            c.setCellValue(Double.parseDouble(valor.replace("%", "").replace(',', '.')) / 100.0);
            c.setCellStyle(porcentaje);
            return;
        }
        if (NUMERICAS.contains(columna) && valor.matches("\\d{1,15}")) {
            c.setCellValue(Long.parseLong(valor));
            return;
        }
        c.setCellValue(valor);
    }
}
