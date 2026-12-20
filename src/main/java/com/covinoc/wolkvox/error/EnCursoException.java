package com.covinoc.wolkvox.error;

/** Ya se está haciendo lo mismo (p. ej. el mismo exporte): se responde 409. */
public class EnCursoException extends RuntimeException {

    public EnCursoException(String mensaje) {
        super(mensaje);
    }
}
