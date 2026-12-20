package com.alertas.wolkvox.error;

import java.util.List;

/** Datos inválidos enviados desde la página. Se responde 400 con la lista de errores. */
public class ValidacionException extends RuntimeException {

    private final List<String> errores;

    public ValidacionException(String error) {
        this(List.of(error));
    }

    public ValidacionException(List<String> errores) {
        super(String.join(" ", errores));
        this.errores = List.copyOf(errores);
    }

    public List<String> errores() {
        return errores;
    }
}
