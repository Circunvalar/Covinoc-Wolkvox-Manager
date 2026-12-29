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
import org.apache.poi.xssf.usermodel.XSSFSheetConditionalFormatting;
import org.apache.poi.xssf.usermodel.XSSFTable;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTTableStyleInfo;

import java.io.IOException;
import java.io.OutputStream;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/**
 * Excel del avance preview: hojas Asignadas y Free con el resumen por asesor (resumen por coordinador
 * arriba y una fila por agente en cada campaña abajo, con filtros y barra de datos), más las hojas
 * Por coordinador y Campañas. Sin macros ni fórmulas: los valores van ya calculados.
 */
public final class ExcelAvance {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    /** Escala de color de Excel por defecto: rojo, amarillo, verde. */
    private static final byte[][] ESCALA = {
            {(byte) 0xF8, (byte) 0x69, (byte) 0x6B}, {(byte) 0xFF, (byte) 0xEB, (byte) 0x84}, {(byte) 0x63, (byte) 0xBE, (byte) 0x7B}};

    /** Color de la barra de datos del %. */
    private static final byte[] BARRA = {(byte) 0x63, (byte) 0x8E, (byte) 0xC6};

    private ExcelAvance() {
    }

    private record Estilos(CellStyle titulo, CellStyle subtitulo, CellStyle numero, CellStyle porcentaje,
                           CellStyle totalTexto, CellStyle totalNumero, CellStyle totalPorcentaje,
                           CellStyle encabezado, CellStyle coordinador) {
    }

    public static void escribir(InformeAvance informe, OutputStream salida) throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook()) {
            Estilos e = estilos(libro);
            String subtitulo = informe.operacion() + " · " + FECHA.format(informe.fecha()) + " · "
                    + (informe.campanas().size() == 1
                    ? "Campaña " + informe.campanas().get(0).campaignId() + " " + informe.campanas().get(0).nombre()
                    : informe.campanas().size() + " campañas");
            if (informe.hayAsignadas()) {
                porAsesor(libro, e, informe, true, subtitulo);
            }
            if (informe.hayFree()) {
                porAsesor(libro, e, informe, false, subtitulo);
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

    /**
     * Hoja "Asignadas" o "Free": arriba el resumen por coordinador (una columna por campaña de ese tipo
     * y el total), abajo una tabla con una fila por agente en cada campaña. Valores ya calculados, sin fórmulas.
     * En asignadas el resumen es el % de gestión (gestionados / clientes); en free, los gestionados.
     */
    private static void porAsesor(XSSFWorkbook libro, Estilos e, InformeAvance informe, boolean asignada, String subtitulo) {
        List<InformeAvance.FilaCampana> campanas = informe.campanas().stream().filter(c -> c.asignada() == asignada).toList();
        List<InformeAvance.FilaDetalle> detalle = informe.detalle().stream().filter(d -> d.asignada() == asignada).toList();
        XSSFSheet hoja = libro.createSheet(asignada ? "Asignadas" : "Free");
        hoja.createRow(0).createCell(0).setCellValue(asignada
                ? "Avance preview · bases asignadas · resumen por asesor"
                : "Avance preview · bases free · resumen por asesor");
        hoja.getRow(0).getCell(0).setCellStyle(e.titulo());
        hoja.createRow(1).createCell(0).setCellValue(subtitulo);
        hoja.getRow(1).getCell(0).setCellStyle(e.subtitulo());

        // Resumen por coordinador: {clientes, gestionados} por campaña y en total
        Map<String, Map<String, int[]>> resumen = new LinkedHashMap<>();
        for (InformeAvance.FilaCoordinador c : informe.coordinadores()) {
            if (detalle.stream().anyMatch(d -> d.coordinador().equals(c.coordinador()))) {
                resumen.put(c.coordinador(), new HashMap<>());
            }
        }
        Map<String, int[]> totales = new HashMap<>();
        for (InformeAvance.FilaDetalle d : detalle) {
            Map<String, int[]> fila = resumen.computeIfAbsent(d.coordinador(), k -> new HashMap<>());
            for (String clave : List.of(d.campaignId(), "")) {
                int[] t = fila.computeIfAbsent(clave, k -> new int[2]);
                t[0] += d.cargados();
                t[1] += d.gestionados();
                int[] g = totales.computeIfAbsent(clave, k -> new int[2]);
                g[0] += d.cargados();
                g[1] += d.gestionados();
            }
        }
        // El resumen empieza en la columna B (la ancha del nombre) para que el coordinador se lea completo
        final int X = 1;
        int fila = 3;
        Row cab = hoja.createRow(fila);
        celda(cab, X, "COORDINADOR", e.encabezado());
        for (int i = 0; i < campanas.size(); i++) {
            celda(cab, X + i + 1, campanas.get(i).campaignId() + " " + campanas.get(i).nombre(), e.encabezado());
        }
        celda(cab, X + campanas.size() + 1, asignada ? "TOTAL" : "TOTAL GESTIONADOS", e.encabezado());
        int primeraResumen = fila + 1;
        for (Map.Entry<String, Map<String, int[]>> r : resumen.entrySet()) {
            Row row = hoja.createRow(++fila);
            celda(row, X, r.getKey(), e.coordinador());
            for (int i = 0; i <= campanas.size(); i++) {
                int[] t = r.getValue().get(i < campanas.size() ? campanas.get(i).campaignId() : "");
                if (t != null && (!asignada || t[0] > 0)) {
                    escribir(row.createCell(X + i + 1), asignada ? (Object) InformeAvance.porcentaje(t[1], t[0]) : (Object) t[1],
                            e.numero(), e.porcentaje());
                }
            }
        }
        int ultimaResumen = fila;
        Row tot = hoja.createRow(++fila);
        celda(tot, X, "TOTAL", e.totalTexto());
        for (int i = 0; i <= campanas.size(); i++) {
            int[] t = totales.getOrDefault(i < campanas.size() ? campanas.get(i).campaignId() : "", new int[2]);
            escribir(tot.createCell(X + i + 1), asignada ? (Object) InformeAvance.porcentaje(t[1], t[0]) : (Object) t[1],
                    e.totalNumero(), e.totalPorcentaje());
        }
        if (ultimaResumen >= primeraResumen) {
            escala(hoja, new CellRangeAddress(primeraResumen, ultimaResumen, X + 1, X + campanas.size() + 1));
        }

        // Detalle por asesor y campaña, como tabla de Excel con filtros
        fila += 2;
        int inicio = fila;
        List<String> titulos = asignada
                ? List.of("ID", "AGENTE", "COORD", "CAMPAÑA", "CLIENTES", "GESTIONADOS", "% DE GESTIÓN", "SIN GESTIONAR")
                : List.of("ID", "AGENTE", "COORD", "CAMPAÑA", "GESTIONADOS", "% DEL TOTAL");
        Row encabezado = hoja.createRow(inicio);
        for (int c = 0; c < titulos.size(); c++) {
            encabezado.createCell(c).setCellValue(titulos.get(c));
        }
        for (InformeAvance.FilaDetalle d : detalle) {
            Row row = hoja.createRow(++fila);
            List<Object> v = new ArrayList<>(List.of(d.ext(), d.nombre(), d.coordinador(), d.campaignId() + " " + d.campana()));
            if (asignada) {
                v.addAll(List.of(d.cargados(), d.gestionados(), d.porcentaje(), d.pendientes()));
            } else {
                v.addAll(List.of(d.gestionados(), d.porcentaje()));
            }
            for (int c = 0; c < v.size(); c++) {
                escribir(row.createCell(c), v.get(c), e.numero(), e.porcentaje());
            }
        }
        int columnaPct = asignada ? 6 : 5;
        if (fila > inicio) {
            tabla(hoja, inicio, fila, titulos.size(), asignada ? "TablaAsignadas" : "TablaFree");
            XSSFSheetConditionalFormatting formatos = hoja.getSheetConditionalFormatting();
            ConditionalFormattingRule barra = formatos.createConditionalFormattingRule(new XSSFColor(BARRA));
            formatos.addConditionalFormatting(new CellRangeAddress[]{new CellRangeAddress(inicio + 1, fila, columnaPct, columnaPct)}, barra);
        }
        int[] anchos = asignada ? new int[]{9, 40, 32, 36, 12, 15, 15, 16} : new int[]{9, 40, 32, 36, 15, 14};
        int columnasResumen = X + campanas.size() + 2;
        for (int c = 0; c < Math.max(anchos.length, columnasResumen); c++) {
            int ancho = c < anchos.length ? anchos[c] : 0;
            if (c > X && c < columnasResumen) {
                int i = c - X - 1;
                ancho = Math.max(ancho, Math.min(30, 4 + (i < campanas.size()
                        ? (campanas.get(i).campaignId() + " " + campanas.get(i).nombre()).length() : 18)));
            }
            hoja.setColumnWidth(c, Math.max(ancho, 10) * 256);
        }
    }

    private static void celda(Row row, int columna, String texto, CellStyle estilo) {
        Cell c = row.createCell(columna);
        c.setCellValue(texto);
        c.setCellStyle(estilo);
    }

    private static void tabla(XSSFSheet hoja, int inicio, int fin, int columnas, String id) {
        XSSFTable tabla = hoja.createTable(new AreaReference(new CellReference(inicio, 0),
                new CellReference(fin, columnas - 1), SpreadsheetVersion.EXCEL2007));
        tabla.setName(id);
        tabla.setDisplayName(id);
        CTTableStyleInfo estilo = tabla.getCTTable().isSetTableStyleInfo()
                ? tabla.getCTTable().getTableStyleInfo() : tabla.getCTTable().addNewTableStyleInfo();
        estilo.setName("TableStyleMedium2");
        estilo.setShowRowStripes(true);
        if (!tabla.getCTTable().isSetAutoFilter()) {
            tabla.getCTTable().addNewAutoFilter().setRef(tabla.getArea().formatAsString());
        }
    }

    /** Escala de color rojo-amarillo-verde. */
    private static void escala(XSSFSheet hoja, CellRangeAddress rango) {
        SheetConditionalFormatting formatos = hoja.getSheetConditionalFormatting();
        ConditionalFormattingRule regla = formatos.createConditionalFormattingColorScaleRule();
        ColorScaleFormatting escala = regla.getColorScaleFormatting();
        escala.setNumControlPoints(3);
        escala.getThresholds()[0].setRangeType(RangeType.MIN);
        escala.getThresholds()[1].setRangeType(RangeType.PERCENTILE);
        escala.getThresholds()[1].setValue(50d);
        escala.getThresholds()[2].setRangeType(RangeType.MAX);
        escala.setColors(new XSSFColor[]{new XSSFColor(ESCALA[0]), new XSSFColor(ESCALA[1]), new XSSFColor(ESCALA[2])});
        formatos.addConditionalFormatting(new CellRangeAddress[]{rango}, regla);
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
        Font blanca = libro.createFont();
        blanca.setBold(true);
        blanca.setColor(org.apache.poi.ss.usermodel.IndexedColors.WHITE.getIndex());
        org.apache.poi.xssf.usermodel.XSSFCellStyle encabezado = libro.createCellStyle();
        encabezado.setFont(blanca);
        encabezado.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 0x44, (byte) 0x72, (byte) 0xC4}));
        encabezado.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        encabezado.setAlignment(HorizontalAlignment.CENTER);
        encabezado.setWrapText(true);
        CellStyle coordinador = libro.createCellStyle();
        coordinador.setFont(negrita);
        return new Estilos(titulo, subtitulo, numero, porcentaje, totalTexto, totalNumero, totalPorcentaje, encabezado, coordinador);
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
