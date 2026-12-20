package com.alertas.wolkvox.reglas;

import com.alertas.wolkvox.error.ArchivoExcelException;
import com.alertas.wolkvox.error.ReglasException;
import com.alertas.wolkvox.excel.EstilosExcel;
import com.alertas.wolkvox.excel.FilaExcel;
import com.alertas.wolkvox.excel.LibroExcel;
import com.alertas.wolkvox.excel.TablaExcel;
import com.alertas.wolkvox.util.Textos;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Excel de reglas para exportar/importar desde la página (hojas "Estados" y "Métricas").
 * El mismo formato lo usan la exportación y la importación.
 */
public final class FormatoReglas {

    public static final String HOJA_ESTADOS = "Estados";
    public static final String HOJA_METRICAS = "Métricas";
    public static final String COL_ESTADO = "Estado";
    public static final String COL_METRICA = "Métrica";
    public static final String COL_TIEMPO = "Tiempo límite (minutos)";
    public static final String COL_EQUIVALE = "Equivale a";
    public static final String COL_ACTIVA = "Activa";
    public static final String COL_NOTAS = "Notas";

    private static final int FILA_ENCABEZADO = 3;
    private static final int FILAS_EDITABLES = 200;

    /** Una regla tal como está en el Excel. */
    public record FilaRegla(String nombre, long segundos, boolean activa, String notas) {
    }

    /** Resultado de leer un Excel de reglas: las filas válidas y los avisos de las que se ignoraron. */
    public record LecturaReglas(List<FilaRegla> estados, List<FilaRegla> metricas, List<String> advertencias) {
    }

    /** Reglas con las que nace una operación nueva. */
    public static final List<FilaRegla> ESTADOS_POR_DEFECTO = List.of(
            new FilaRegla("Break", 15 * 60, true, "Pausa"),
            new FilaRegla("Almuerzo", 60 * 60, true, ""),
            new FilaRegla("Baño", 5 * 60, true, ""),
            new FilaRegla("Capacitacion", 60 * 60, true, ""));

    public static final List<FilaRegla> METRICAS_POR_DEFECTO = List.of(
            new FilaRegla("acw_time", 30 * 60, true, "Tiempo acumulado en ACW (después de cada llamada)"),
            new FilaRegla("aht_time", 8 * 60, true, "Tiempo promedio de atención por llamada (AHT)"),
            new FilaRegla("ring_time", 5 * 60, false, "Tiempo acumulado timbrando antes de contestar"),
            new FilaRegla("ready_time", 60 * 60, false, "Tiempo acumulado disponible (Ready)"),
            new FilaRegla("inbound_time", 300 * 60, false, "Tiempo acumulado en llamadas entrantes"));

    private FormatoReglas() {
    }

    // =====================================================================
    // Exportar
    // =====================================================================

    public static byte[] crear(List<FilaRegla> estados, List<FilaRegla> metricas) throws ArchivoExcelException {
        try (Workbook libro = new XSSFWorkbook()) {
            EstilosExcel estilos = new EstilosExcel(libro);
            hoja(libro, estilos, HOJA_ESTADOS, COL_ESTADO,
                    "Reglas por ESTADO: alerta si el agente lleva más del tiempo límite en ese estado.",
                    "Escribe el estado exactamente como lo muestra Wolkvox (no importan mayúsculas ni tildes).",
                    estados);
            hoja(libro, estilos, HOJA_METRICAS, COL_METRICA,
                    "Reglas por MÉTRICA ACUMULADA del día (opcional): alerta si el agente supera el tiempo límite.",
                    "La métrica es el nombre del campo en Wolkvox. Pon Activa = NO para no usarla.",
                    metricas);
            estilos.hojaInstrucciones(libro, "Cómo llenar las reglas",
                    "1. En la hoja \"Estados\" escribe una fila por cada estado de Wolkvox que quieras vigilar.",
                    "2. \"Tiempo límite (minutos)\": cuánto puede durar el agente en ese estado. Ej.: 15. "
                            + "Para segundos usa decimales: 0,5 = 30 segundos.",
                    "3. \"Activa\": SI = la regla se usa. NO = se ignora sin tener que borrarla.",
                    "4. La columna \"Equivale a\" se calcula sola, solo para que veas el tiempo en horas:minutos:segundos.",
                    "5. La hoja \"Métricas\" es opcional: tiempos acumulados del día como acw_time.",
                    "6. Sube el archivo en la página, pestaña Reglas > Importar Excel. Reemplaza las reglas actuales.");
            return LibroExcel.aBytes(libro);
        } catch (IOException e) {
            throw new ArchivoExcelException("No se pudo crear el Excel de reglas: " + e.getMessage(), e);
        }
    }

    private static void hoja(Workbook libro, EstilosExcel estilos, String nombreHoja, String colNombre,
                             String titulo, String ayuda, List<FilaRegla> reglas) {
        Sheet hoja = libro.createSheet(nombreHoja);
        EstilosExcel.celda(hoja.createRow(0), 0, titulo, estilos.titulo);
        EstilosExcel.celda(hoja.createRow(1), 0, ayuda, estilos.ayuda);
        EstilosExcel.encabezados(hoja, FILA_ENCABEZADO, estilos.encabezado,
                colNombre, COL_TIEMPO, COL_EQUIVALE, COL_ACTIVA, COL_NOTAS);

        int ultima = FILA_ENCABEZADO + Math.max(FILAS_EDITABLES, reglas.size());
        for (int r = FILA_ENCABEZADO + 1; r <= ultima; r++) {
            Row fila = hoja.createRow(r);
            int i = r - FILA_ENCABEZADO - 1;
            FilaRegla regla = i < reglas.size() ? reglas.get(i) : null;
            EstilosExcel.celda(fila, 0, regla == null ? "" : regla.nombre(), estilos.entrada);
            fila.createCell(1).setCellStyle(estilos.entrada);
            if (regla != null) {
                fila.getCell(1).setCellValue(regla.segundos() / 60.0);
            }
            String ref = "B" + (r + 1);
            fila.createCell(2).setCellFormula("IF(" + ref + "=\"\",\"\",IFERROR(TEXT(" + ref + "/1440,\"[h]:mm:ss\"),\"\"))");
            EstilosExcel.celda(fila, 3, regla == null ? "" : (regla.activa() ? "SI" : "NO"), estilos.entrada);
            EstilosExcel.celda(fila, 4, regla == null || regla.notas() == null ? "" : regla.notas(), estilos.normal);
        }
        EstilosExcel.decimal(hoja, 1, FILA_ENCABEZADO + 1, ultima, 0.01, 1440,
                "Escribe los minutos como número (ej. 15, o 0,5 para 30 segundos).");
        EstilosExcel.listaSiNo(hoja, 3, FILA_ENCABEZADO + 1, ultima);

        hoja.setColumnWidth(0, 26 * 256);
        hoja.setColumnWidth(1, 24 * 256);
        hoja.setColumnWidth(2, 14 * 256);
        hoja.setColumnWidth(3, 10 * 256);
        hoja.setColumnWidth(4, 55 * 256);
        hoja.createFreezePane(0, FILA_ENCABEZADO + 1);
    }

    // =====================================================================
    // Importar
    // =====================================================================

    /**
     * Lee el Excel. Es tolerante: una fila con error se ignora y se informa como advertencia;
     * solo falla si el archivo o la hoja "Estados" no se pueden leer.
     */
    public static LecturaReglas leer(byte[] contenido, String nombre) throws ReglasException {
        try (Workbook libro = LibroExcel.abrir(contenido, nombre)) {
            List<String> advertencias = new ArrayList<>();
            Sheet hojaEstados = LibroExcel.hojaObligatoria(libro, HOJA_ESTADOS, nombre);
            List<FilaRegla> estados = leerHoja(hojaEstados, nombre, COL_ESTADO, "estado", advertencias);
            Optional<Sheet> hojaMetricas = LibroExcel.hoja(libro, HOJA_METRICAS);
            List<FilaRegla> metricas = hojaMetricas.isPresent()
                    ? leerHoja(hojaMetricas.get(), nombre, COL_METRICA, "métrica", advertencias)
                    : List.of();
            return new LecturaReglas(estados, metricas, advertencias);
        } catch (ArchivoExcelException e) {
            throw new ReglasException(e.getMessage(), e);
        } catch (IOException e) {
            throw new ReglasException("No se pudo leer " + nombre + ": " + e.getMessage(), e);
        }
    }

    private static List<FilaRegla> leerHoja(Sheet hoja, String archivo, String columnaNombre, String queEs,
                                            List<String> advertencias) throws ArchivoExcelException {
        TablaExcel tabla = TablaExcel.leer(hoja, archivo, List.of(columnaNombre, COL_TIEMPO));
        List<FilaRegla> reglas = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (FilaExcel fila : tabla.filas()) {
            String nombre = fila.texto(columnaNombre);
            if (nombre.isEmpty()) {
                if (!fila.texto(COL_TIEMPO).isEmpty()) {
                    advertencias.add(fila.ubicacion() + ": falta el nombre del " + queEs + "; se ignoró.");
                }
                continue;
            }
            try {
                boolean activa = fila.siNo(COL_ACTIVA).orElse(true);
                Optional<Long> segundos = fila.segundosDesdeMinutos(COL_TIEMPO);
                if (segundos.isEmpty() || segundos.get() <= 0) {
                    advertencias.add(fila.ubicacion() + ": '" + nombre + "' no tiene un tiempo límite mayor que cero; se ignoró.");
                    continue;
                }
                if (!vistos.add(Textos.normalizar(nombre))) {
                    advertencias.add(fila.ubicacion() + ": '" + nombre + "' está repetido; se usó la primera fila.");
                    continue;
                }
                reglas.add(new FilaRegla(nombre, segundos.get(), activa, fila.texto(COL_NOTAS)));
            } catch (IllegalArgumentException e) {
                advertencias.add(fila.ubicacion() + " ('" + nombre + "'): " + e.getMessage() + "; se ignoró.");
            }
        }
        return reglas;
    }
}
