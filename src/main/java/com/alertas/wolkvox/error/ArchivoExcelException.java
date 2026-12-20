package com.alertas.wolkvox.error;

/** Un Excel de configuración no existe, no se puede abrir o no tiene la forma esperada. */
public class ArchivoExcelException extends AlertasException {

    public ArchivoExcelException(String mensaje) {
        super(mensaje);
    }

    public ArchivoExcelException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
