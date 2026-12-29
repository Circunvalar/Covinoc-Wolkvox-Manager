package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.util.Textos;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Lee una bitácora en Excel (la manual del SharePoint o la de la app). Solo lectura: copia el archivo
 * a un temporal y lee la copia, así nunca se modifica ni se bloquea el original.
 */
public final class BitacoraManual {

    private static final int FILAS_PARA_ENCABEZADO = 30;

    private BitacoraManual() {
    }

    public static List<FilaExcel> leer(Path xlsx) throws IOException {
        Path copia = Files.createTempFile("bitacora-lectura-", ".xlsx");
        try {
            Files.copy(xlsx, copia, StandardCopyOption.REPLACE_EXISTING);
            try (InputStream in = Files.newInputStream(copia); Workbook libro = WorkbookFactory.create(in)) {
                return leer(libro.getSheetAt(0));
            }
        } finally {
            Files.deleteIfExists(copia);
        }
    }

    private static List<FilaExcel> leer(Sheet hoja) throws IOException {
        DataFormatter formato = new DataFormatter(Locale.ROOT);
        List<String> esperado = FilaExcel.ENCABEZADO.stream().map(Textos::normalizar).toList();
        int filaEncabezado = -1;
        int[] columnaDe = new int[esperado.size()];
        for (int r = hoja.getFirstRowNum(); r <= Math.min(hoja.getLastRowNum(), FILAS_PARA_ENCABEZADO) && filaEncabezado < 0; r++) {
            Row row = hoja.getRow(r);
            if (row == null) {
                continue;
            }
            Arrays.fill(columnaDe, -1);
            int encontrados = 0;
            for (Cell c : row) {
                int i = esperado.indexOf(Textos.normalizar(formato.formatCellValue(c)));
                if (i >= 0 && columnaDe[i] < 0) {
                    columnaDe[i] = c.getColumnIndex();
                    encontrados++;
                }
            }
            if (columnaDe[FilaExcel.FECHA] >= 0 && columnaDe[FilaExcel.ID] >= 0 && encontrados >= 5) {
                filaEncabezado = r;
            }
        }
        if (filaEncabezado < 0) {
            throw new IOException("No se encontró el encabezado de la bitácora (FECHA, ID_CAMPAÑA, NOMBRE DE LISTA...) en la primera hoja.");
        }
        List<FilaExcel> filas = new ArrayList<>();
        for (int r = filaEncabezado + 1; r <= hoja.getLastRowNum(); r++) {
            Row row = hoja.getRow(r);
            if (row == null) {
                continue;
            }
            List<String> valores = new ArrayList<>();
            boolean vacia = true;
            for (int i = 0; i < columnaDe.length; i++) {
                String v = columnaDe[i] < 0 ? "" : texto(row.getCell(columnaDe[i]), i, formato);
                vacia &= v.isBlank();
                valores.add(v);
            }
            if (!vacia) {
                filas.add(new FilaExcel(valores));
            }
        }
        return filas;
    }

    private static String texto(Cell c, int columna, DataFormatter formato) {
        if (c == null) {
            return "";
        }
        CellType tipo = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (tipo == CellType.NUMERIC) {
            double n = c.getNumericCellValue();
            if (columna == FilaExcel.FECHA && (DateUtil.isCellDateFormatted(c) || (n > 20000 && n < 80000))) {
                return DateUtil.getLocalDateTime(n).toLocalDate().format(FilaExcel.DIA);
            }
            if ((columna == FilaExcel.HORA_INICIO || columna == FilaExcel.HORA_FINAL) && n >= 0 && n < 1) {
                int minutos = (int) Math.round(n * 24 * 60);
                return FilaExcel.hora(String.format("%02d:%02d", minutos / 60 % 24, minutos % 60));
            }
            if (columna == FilaExcel.PORCENTAJE) {
                return Math.round(n <= 1.5 ? n * 100 : n) + "%";
            }
            if (n == Math.rint(n) && Math.abs(n) < 1e15) {
                return String.valueOf((long) n);
            }
            return formato.formatRawCellContents(n, -1, "General");
        }
        if (tipo == CellType.STRING) {
            return c.getStringCellValue().trim();
        }
        if (tipo == CellType.BOOLEAN) {
            return String.valueOf(c.getBooleanCellValue());
        }
        return "";
    }
}
