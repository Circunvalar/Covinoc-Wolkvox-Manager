package com.covinoc.wolkvox.exportes;

/**
 * Cifras de un exporte: registros recibidos y total que informa Wolkvox (null si no lo informa).
 */
public record ResumenExporte(int registros, Integer totalWolkvox) {

    /** Máximo de registros que entrega Wolkvox en una sola descarga. */
    public static final int TOPE_WOLKVOX = 60_000;

    /** RF-EXP-09: el total no coincide o la respuesta llegó al tope de Wolkvox. */
    public boolean posiblementeIncompleto() {
        return (totalWolkvox != null && totalWolkvox != registros) || registros >= TOPE_WOLKVOX;
    }
}
