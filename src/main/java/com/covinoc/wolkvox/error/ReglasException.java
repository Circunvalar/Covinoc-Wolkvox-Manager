package com.covinoc.wolkvox.error;

/** No se pudieron leer las reglas de tiempo (reglas.xlsx). */
public class ReglasException extends AlertasException {

    public ReglasException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
