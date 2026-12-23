package com.covinoc.wolkvox.avance;

import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ColorScaleFormatting;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.ConditionalFormattingThreshold.RangeType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.util.AreaReference;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTTableStyleInfo;

import java.io.IOException;
import java.io.OutputStream;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Excel del avance preview: una hoja por vista (asignadas, free, por coordinador, campañas), cada
 * una como tabla de Excel (filtros en el encabezado, filas alternas) con el encabezado fijo y una
 * escala de color de rojo a verde en el porcentaje. Sin macros: Excel suele bloquearlas.
 */
public final class ExcelAvance {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Escala de color de Excel por defecto: rojo, amarillo, verde. */
    private static final byte[][] ESCALA = {
            {(byte) 0xF8, (byte) 0x69, (byte) 0x6B}, {(byte) 0xFF, (byte) 0xEB, (byte) 0x84}, {(byte) 0x63, (byte) 0xBE, (byte) 0x7B}};

    private ExcelAvance() {
    }

    private record Estilos(CellStyle titulo, CellStyle subtitulo, CellStyle numero, CellStyle porcentaje,
                           CellStyle totalTexto, CellStyle totalNumero, CellStyle totalPorcentaje) {
    }

    public static void escribir(InformeAvance informe, OutputStream salida) throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook()) {
            Estilos e = estilos(libro);
            String subtitulo = informe.operacion() + " · " + FECHA.format(informe.fecha()) + " · "
                    + (informe.campanas().size() == 1
                    ? "Campaña " + informe.campanas().get(0).campaignId() + " " + informe.campanas().get(0).nombre()
                    : informe.campanas().size() + " campañas");
            if (informe.hayAsignadas()) {
                List<Object[]> filas = new ArrayList<>();
                informe.asignadas().forEach(f -> filas.add(new Object[]{f.ext(), f.nombre(), f.coordinador(), f.cargados(),
                        f.pendientes(), f.gestionados(), f.porcentaje()}));
                hoja(libro, e, "Asignadas", "Avance preview · bases asignadas", subtitulo,
                        List.of("EXT", "NOMBRE", "COORDINADOR", "CARGADOS", "PENDIENTE", "GESTIONADOS", "%"),
                        new int[]{10, 42, 38, 12, 12, 14, 9}, filas, null);
            }
            if (informe.hayFree()) {
                List<Object[]> filas = new ArrayList<>();
                informe.free().forEach(f -> filas.add(new Object[]{f.ext(), f.nombre(), f.coordinador(), f.gestionados(),
                        f.participacion()}));
                hoja(libro, e, "Free", "Avance preview · bases free (cualquier agente toma cualquier registro)", subtitulo,
                        List.of("EXT", "NOMBRE", "COORDINADOR", "GESTIONADOS", "% DEL TOTAL"),
                        new int[]{10, 42, 38, 14, 13}, filas, null);
            }
            boolean free = informe.hayFree();
            boolean asignadas = informe.hayAsignadas();
            List<String> titulos = new ArrayList<>(List.of("COORDINADOR", "AGENTES"));
            if (asignadas) {
                titulos.addAll(List.of("CARGADOS", "PENDIENTE", "GESTIONADOS", "%"));
            }
            if (free) {
                titulos.add("GESTIONADOS FREE");
            }
            List<Object[]> coord = new ArrayList<>();
            int[] tot = new int[5];
            for (InformeAvance.FilaCoordinador f : informe.coordinadores()) {
                List<Object> fila = new ArrayList<>(List.of(f.coordinador(), f.agentes()));
                if (asignadas) {
                    fila.addAll(List.of(f.cargados(), f.pendientes(), f.gestionados(), f.porcentaje()));
                }
                if (free) {
                    fila.add(f.gestionadosFree());
                }
                coord.add(fila.toArray());
                tot[0] += f.agentes();
                tot[1] += f.cargados();
                tot[2] += f.pendientes();
                tot[3] += f.gestionados();
                tot[4] += f.gestionadosFree();
            }
            List<Object> total = new ArrayList<>(List.of("TOTAL", tot[0]));
            if (asignadas) {
                total.addAll(List.of(tot[1], tot[2], tot[3], InformeAvance.porcentaje(tot[3], tot[1])));
            }
            if (free) {
                total.add(tot[4]);
            }
            int[] anchos = new int[titulos.size()];
            anchos[0] = 38;
            for (int i = 1; i < anchos.length; i++) {
                anchos[i] = 14;
            }
            hoja(libro, e, "Por coordinador", "Avance preview · por coordinador", subtitulo, titulos, anchos, coord, total.toArray());

            List<Object[]> campanas = new ArrayList<>();
            informe.campanas().forEach(c -> campanas.add(new Object[]{c.campaignId(), c.nombre(), c.tipo(), c.cargados(),
                    c.pendientes(), c.gestionados(), c.porcentaje()}));
            InformeAvance.FilaCampana t = informe.total();
            hoja(libro, e, "Campañas", "Avance preview · por campaña", subtitulo,
                    List.of("ID", "CAMPAÑA", "TIPO", "CARGADOS", "PENDIENTE", "GESTIONADOS", "%"),
                    new int[]{10, 40, 20, 12, 12, 14, 9}, campanas,
                    new Object[]{"TOTAL", "", "", t.cargados(), t.pendientes(), t.gestionados(), t.porcentaje()});
            libro.write(salida);
        }
    }

    private static void hoja(XSSFWorkbook libro, Estilos e, String nombre, String titulo, String subtitulo,
                             List<String> encabezado, int[] anchos, List<Object[]> filas, Object[] total) {
        XSSFSheet hoja = libro.createSheet(nombre);
        hoja.createRow(0).createCell(0).setCellValue(titulo);
        hoja.getRow(0).getCell(0).setCellStyle(e.titulo());
        hoja.createRow(1).createCell(0).setCellValue(subtitulo);
        hoja.getRow(1).getCell(0).setCellStyle(e.subtitulo());
        int inicio = 3;
        Row cabecera = hoja.createRow(inicio);
        for (int c = 0; c < encabezado.size(); c++) {
            cabecera.createCell(c).setCellValue(encabezado.get(c));
            hoja.setColumnWidth(c, anchos[c] * 256);
        }
        int r = inicio;
        List<Integer> columnasPorcentaje = new ArrayList<>();
        for (Object[] fila : filas) {
            Row row = hoja.createRow(++r);
            for (int c = 0; c < fila.length; c++) {
                escribir(row.createCell(c), fila[c], e.numero(), e.porcentaje());
                if (fila[c] instanceof Double && !columnasPorcentaje.contains(c)) {
                    columnasPorcentaje.add(c);
                }
            }
        }
        int ultimaFila = r;
        if (!filas.isEmpty()) {
            XSSFTable tabla = hoja.createTable(new AreaReference(new CellReference(inicio, 0),
                    new CellReference(ultimaFila, encabezado.size() - 1), SpreadsheetVersion.EXCEL2007));
            String id = "Tabla" + nombre.replaceAll("[^A-Za-z]", "");
            tabla.setName(id);
            tabla.setDisplayName(id);
            CTTableStyleInfo estilo = tabla.getCTTable().isSetTableStyleInfo()
                    ? tabla.getCTTable().getTableStyleInfo() : tabla.getCTTable().addNewTableStyleInfo();
            estilo.setName("TableStyleMedium2");
            estilo.setShowRowStripes(true);
            if (!tabla.getCTTable().isSetAutoFilter()) {
                tabla.getCTTable().addNewAutoFilter().setRef(tabla.getArea().formatAsString());
            }
            SheetConditionalFormatting formatos = hoja.getSheetConditionalFormatting();
            for (int c : columnasPorcentaje) {
                ConditionalFormattingRule regla = formatos.createConditionalFormattingColorScaleRule();
                ColorScaleFormatting escala = regla.getColorScaleFormatting();
                escala.setNumControlPoints(3);
                escala.getThresholds()[0].setRangeType(RangeType.MIN);
                escala.getThresholds()[1].setRangeType(RangeType.PERCENTILE);
                escala.getThresholds()[1].setValue(50d);
                escala.getThresholds()[2].setRangeType(RangeType.MAX);
                escala.setColors(new XSSFColor[]{new XSSFColor(ESCALA[0]), new XSSFColor(ESCALA[1]), new XSSFColor(ESCALA[2])});
                formatos.addConditionalFormatting(new CellRangeAddress[]{new CellRangeAddress(inicio + 1, ultimaFila, c, c)}, regla);
            }
        }
        if (total != null) {
            Row row = hoja.createRow(ultimaFila + 1);
            for (int c = 0; c < total.length; c++) {
                escribir(row.createCell(c), total[c], e.totalNumero(), e.totalPorcentaje());
                if (total[c] instanceof String) {
                    row.getCell(c).setCellStyle(e.totalTexto());
                }
            }
        }
        hoja.createFreezePane(0, inicio + 1);
    }

    private static void escribir(Cell celda, Object valor, CellStyle numero, CellStyle porcentaje) {
        if (valor instanceof Double d) {
            celda.setCellValue(d);
            celda.setCellStyle(porcentaje);
        } else if (valor instanceof Integer i) {
            celda.setCellValue(i);
            celda.setCellStyle(numero);
        } else {
            celda.setCellValue(valor == null ? "" : valor.toString());
        }
    }

    private static Estilos estilos(XSSFWorkbook libro) {
        Font grande = libro.createFont();
        grande.setBold(true);
        grande.setFontHeightInPoints((short) 14);
        CellStyle titulo = libro.createCellStyle();
        titulo.setFont(grande);
        Font gris = libro.createFont();
        gris.setColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_50_PERCENT.getIndex());
        CellStyle subtitulo = libro.createCellStyle();
        subtitulo.setFont(gris);
        CellStyle numero = libro.createCellStyle();
        numero.setAlignment(HorizontalAlignment.CENTER);
        Font negrita = libro.createFont();
        negrita.setBold(true);
        CellStyle porcentaje = libro.createCellStyle();
        porcentaje.setDataFormat(libro.createDataFormat().getFormat("0%"));
        porcentaje.setAlignment(HorizontalAlignment.CENTER);
        porcentaje.setFont(negrita);
        CellStyle totalTexto = total(libro, negrita, null);
        CellStyle totalNumero = total(libro, negrita, null);
        totalNumero.setAlignment(HorizontalAlignment.CENTER);
        CellStyle totalPorcentaje = total(libro, negrita, "0%");
        totalPorcentaje.setAlignment(HorizontalAlignment.CENTER);
        return new Estilos(titulo, subtitulo, numero, porcentaje, totalTexto, totalNumero, totalPorcentaje);
    }

    private static CellStyle total(XSSFWorkbook libro, Font negrita, String formato) {
        CellStyle s = libro.createCellStyle();
        s.setFont(negrita);
        s.setBorderTop(BorderStyle.MEDIUM);
        s.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.GREY_25_PERCENT.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        if (formato != null) {
            s.setDataFormat(libro.createDataFormat().getFormat(formato));
        }
        return s;
    }
}
