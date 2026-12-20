package com.covinoc.wolkvox.error;

/** No se pudo escribir el Excel del reporte. */
public class ReporteExcelException extends AlertasException {

    public ReporteExcelException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
