package com.alertas.wolkvox.excel;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddressList;

/** Estilos y utilidades comunes para los Excel que genera el programa (reportes y plantillas). */
public final class EstilosExcel {

    public final CellStyle encabezado;
    public final CellStyle alerta;
    /** Celda que el usuario debe llenar (fondo amarillo claro). */
    public final CellStyle entrada;
    /** Texto de ayuda (gris, ajustado). */
    public final CellStyle ayuda;
    public final CellStyle titulo;
    public final CellStyle normal;

    public EstilosExcel(Workbook libro) {
        encabezado = libro.createCellStyle();
        Font blanca = libro.createFont();
        blanca.setBold(true);
        blanca.setColor(IndexedColors.WHITE.getIndex());
        encabezado.setFont(blanca);
        encabezado.setFillForegroundColor(IndexedColors.DARK_BLUE.getIndex());
        encabezado.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        encabezado.setBorderBottom(BorderStyle.THIN);
        encabezado.setWrapText(true);

        alerta = libro.createCellStyle();
        Font roja = libro.createFont();
        roja.setBold(true);
        roja.setColor(IndexedColors.DARK_RED.getIndex());
        alerta.setFont(roja);
        alerta.setFillForegroundColor(IndexedColors.ROSE.getIndex());
        alerta.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        entrada = libro.createCellStyle();
        entrada.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
        entrada.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        entrada.setBorderBottom(BorderStyle.HAIR);
        entrada.setBorderTop(BorderStyle.HAIR);
        entrada.setBorderLeft(BorderStyle.HAIR);
        entrada.setBorderRight(BorderStyle.HAIR);

        ayuda = libro.createCellStyle();
        Font gris = libro.createFont();
        gris.setItalic(true);
        gris.setColor(IndexedColors.GREY_50_PERCENT.getIndex());
        ayuda.setFont(gris);
        ayuda.setWrapText(true);

        titulo = libro.createCellStyle();
        Font grande = libro.createFont();
        grande.setBold(true);
        grande.setFontHeightInPoints((short) 14);
        titulo.setFont(grande);

        normal = libro.createCellStyle();
        normal.setWrapText(true);
    }

    public static Cell celda(Row fila, int columna, String valor, CellStyle estilo) {
        Cell c = fila.createCell(columna);
        c.setCellValue(valor);
        if (estilo != null) {
            c.setCellStyle(estilo);
        }
        return c;
    }

    public static void encabezados(Sheet hoja, int fila, CellStyle estilo, String... titulos) {
        Row r = hoja.createRow(fila);
        for (int c = 0; c < titulos.length; c++) {
            celda(r, c, titulos[c], estilo);
        }
    }

    /** Lista desplegable SI/NO en un rango de filas de una columna. */
    public static void listaSiNo(Sheet hoja, int columna, int filaDesde, int filaHasta) {
        lista(hoja, columna, filaDesde, filaHasta, new String[]{"SI", "NO"}, true);
    }

    /**
     * @param estricta true = solo se aceptan los valores de la lista; false = solo advierte
     */
    public static void lista(Sheet hoja, int columna, int filaDesde, int filaHasta, String[] valores, boolean estricta) {
        DataValidationHelper ayudante = hoja.getDataValidationHelper();
        DataValidationConstraint restriccion = ayudante.createExplicitListConstraint(valores);
        DataValidation validacion = ayudante.createValidation(restriccion,
                new CellRangeAddressList(filaDesde, filaHasta, columna, columna));
        validacion.setErrorStyle(estricta ? DataValidation.ErrorStyle.STOP : DataValidation.ErrorStyle.WARNING);
        validacion.setShowErrorBox(true);
        validacion.createErrorBox("Valor no válido", "Elige un valor de la lista: " + String.join(", ", valores));
        hoja.addValidationData(validacion);
    }

    /** Solo números decimales entre min y max. */
    public static void decimal(Sheet hoja, int columna, int filaDesde, int filaHasta, double min, double max,
                               String mensaje) {
        DataValidationHelper ayudante = hoja.getDataValidationHelper();
        DataValidationConstraint restriccion = ayudante.createDecimalConstraint(
                DataValidationConstraint.OperatorType.BETWEEN, String.valueOf(min), String.valueOf(max));
        DataValidation validacion = ayudante.createValidation(restriccion,
                new CellRangeAddressList(filaDesde, filaHasta, columna, columna));
        validacion.setShowErrorBox(true);
        validacion.createErrorBox("Valor no válido", mensaje);
        hoja.addValidationData(validacion);
    }

    /** Hoja "Instrucciones" con un título y un párrafo por línea. */
    public void hojaInstrucciones(Workbook libro, String tituloHoja, String... lineas) {
        Sheet hoja = libro.createSheet("Instrucciones");
        hoja.setColumnWidth(0, 110 * 256);
        celda(hoja.createRow(0), 0, tituloHoja, titulo);
        int r = 2;
        for (String linea : lineas) {
            celda(hoja.createRow(r++), 0, linea, normal);
        }
    }
}
