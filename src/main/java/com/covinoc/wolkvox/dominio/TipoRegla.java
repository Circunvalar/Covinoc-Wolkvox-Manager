package com.covinoc.wolkvox.dominio;

public enum TipoRegla {
    /** Tiempo en el estado actual (ej. Break más de 15 min). */
    ESTADO("Estado"),
    /** Métrica acumulada del día (ej. acw_time más de 30 min). */
    METRICA("Métrica"),
    /** Desconexión larga que un analista decidió reportar (no es una regla configurable). */
    DESCONEXION("Desconexión");

    private final String etiqueta;

    TipoRegla(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }
}
