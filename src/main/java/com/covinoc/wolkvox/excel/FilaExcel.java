package com.covinoc.wolkvox.excel;

import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.util.Tiempo;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;

import java.util.Map;
import java.util.Optional;

/** Una fila de datos de una {@link TablaExcel}, con lectores de valores tolerantes a cómo escribe la gente. */
public final class FilaExcel {

    private final Row fila;
    private final Map<String, Integer> columnas;
    private final DataFormatter formato;
    private final FormulaEvaluator evaluador;
    private final String origen;

    FilaExcel(Row fila, Map<String, Integer> columnas, DataFormatter formato, FormulaEvaluator evaluador, String origen) {
        this.fila = fila;
        this.columnas = columnas;
        this.formato = formato;
        this.evaluador = evaluador;
        this.origen = origen;
    }

    /** Número de fila tal como se ve en Excel (empieza en 1). */
    public int numero() {
        return fila.getRowNum() + 1;
    }

    /** Ej. "reglas.xlsx (hoja Estados), fila 5", para los mensajes de error. */
    public String ubicacion() {
        return origen + ", fila " + numero();
    }

    /** Texto de la celda tal como se ve en Excel; "" si la columna no existe o está vacía. */
    public String texto(String columna) {
        Cell c = celda(columna);
        if (c == null) {
            return "";
        }
        try {
            return formato.formatCellValue(c, evaluador).trim();
        } catch (RuntimeException e) {
            return formato.formatCellValue(c).trim();
        }
    }

    /** true si todas las columnas con encabezado están vacías. */
    boolean vacia() {
        return columnas.keySet().stream().allMatch(col -> texto(col).isEmpty());
    }

    /**
     * Lee un tiempo límite expresado en minutos. Acepta:
     * un número (15, 0,5), una hora de Excel (0:15:00) o un texto HH:MM:SS.
     *
     * @return segundos, o vacío si la celda está vacía
     * @throws IllegalArgumentException con un mensaje listo para mostrar
     */
    public Optional<Long> segundosDesdeMinutos(String columna) {
        Cell c = celda(columna);
        if (c == null || texto(columna).isEmpty()) {
            return Optional.empty();
        }
        CellType tipo = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
        if (tipo == CellType.NUMERIC) {
            double valor = c.getNumericCellValue();
            long segundos = DateUtil.isCellDateFormatted(c) ? Math.round(valor * 86_400) : Math.round(valor * 60);
            return Optional.of(segundos);
        }
        return Optional.of(Tiempo.segundosDesdeEntrada(texto(columna)));
    }

    /**
     * Lee SI/NO. Acepta SI, SÍ, S, X, TRUE, 1 y NO, N, FALSE, 0 (sin importar mayúsculas).
     *
     * @return vacío si la celda está vacía
     * @throws IllegalArgumentException si tiene otro valor
     */
    public Optional<Boolean> siNo(String columna) {
        String valor = Textos.normalizar(texto(columna));
        return switch (valor) {
            case "" -> Optional.empty();
            case "si", "s", "x", "true", "verdadero", "1", "yes" -> Optional.of(true);
            case "no", "n", "false", "falso", "0" -> Optional.of(false);
            default -> throw new IllegalArgumentException("'" + texto(columna) + "' no es válido, escribe SI o NO");
        };
    }

    private Cell celda(String columna) {
        Integer indice = columnas.get(Textos.normalizar(columna));
        return indice == null ? null : fila.getCell(indice);
    }
}
