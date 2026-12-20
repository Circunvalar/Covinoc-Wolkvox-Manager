package com.covinoc.wolkvox.excel;

import com.covinoc.wolkvox.error.ArchivoExcelException;
import com.covinoc.wolkvox.util.Textos;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Una hoja de Excel vista como tabla: una fila de encabezados y filas de datos.
 * <p>
 * Los encabezados se buscan en las primeras 20 filas (puede haber un título arriba) y se
 * comparan sin mayúsculas ni tildes. Las columnas extra se ignoran.
 */
public final class TablaExcel {

    private static final int FILAS_BUSQUEDA_ENCABEZADO = 20;

    private final String origen;
    private final Map<String, Integer> columnas;
    private final List<FilaExcel> filas;

    private TablaExcel(String origen, Map<String, Integer> columnas, List<FilaExcel> filas) {
        this.origen = origen;
        this.columnas = columnas;
        this.filas = filas;
    }

    /**
     * @param archivo      nombre del archivo, para los mensajes
     * @param obligatorias encabezados que deben existir; el primero se usa para ubicar la fila de encabezados
     */
    public static TablaExcel leer(Sheet hoja, String archivo, List<String> obligatorias) throws ArchivoExcelException {
        String origen = archivo + " (hoja " + hoja.getSheetName() + ")";
        DataFormatter formato = new DataFormatter();
        FormulaEvaluator evaluador = hoja.getWorkbook().getCreationHelper().createFormulaEvaluator();

        Row encabezado = buscarEncabezado(hoja, formato, obligatorias.get(0), origen);
        Map<String, Integer> columnas = new LinkedHashMap<>();
        for (Cell c : encabezado) {
            String nombre = Textos.normalizar(formato.formatCellValue(c));
            if (!nombre.isEmpty()) {
                columnas.putIfAbsent(nombre, c.getColumnIndex());
            }
        }
        List<String> faltantes = obligatorias.stream()
                .filter(o -> !columnas.containsKey(Textos.normalizar(o))).toList();
        if (!faltantes.isEmpty()) {
            throw new ArchivoExcelException(origen + ": faltan las columnas " + faltantes
                    + ". Columnas encontradas: " + columnas.keySet());
        }

        List<FilaExcel> filas = new ArrayList<>();
        for (int r = encabezado.getRowNum() + 1; r <= hoja.getLastRowNum(); r++) {
            Row fila = hoja.getRow(r);
            if (fila != null) {
                FilaExcel f = new FilaExcel(fila, columnas, formato, evaluador, origen);
                if (!f.vacia()) {
                    filas.add(f);
                }
            }
        }
        return new TablaExcel(origen, columnas, filas);
    }

    private static Row buscarEncabezado(Sheet hoja, DataFormatter formato, String columna, String origen)
            throws ArchivoExcelException {
        String buscado = Textos.normalizar(columna);
        int limite = Math.min(hoja.getLastRowNum(), FILAS_BUSQUEDA_ENCABEZADO);
        for (int r = Math.max(hoja.getFirstRowNum(), 0); r <= limite; r++) {
            Row fila = hoja.getRow(r);
            if (fila == null) {
                continue;
            }
            for (Cell c : fila) {
                if (Textos.normalizar(formato.formatCellValue(c)).equals(buscado)) {
                    return fila;
                }
            }
        }
        throw new ArchivoExcelException(origen + ": no se encontró la columna '" + columna
                + "' en las primeras " + FILAS_BUSQUEDA_ENCABEZADO + " filas.");
    }

    public boolean tieneColumna(String nombre) {
        return columnas.containsKey(Textos.normalizar(nombre));
    }

    public List<FilaExcel> filas() {
        return filas;
    }

    public String origen() {
        return origen;
    }
}
