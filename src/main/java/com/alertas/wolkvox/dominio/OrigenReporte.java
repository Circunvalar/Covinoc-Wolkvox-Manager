package com.alertas.wolkvox.dominio;

public enum OrigenReporte {
    MANUAL("manual"),
    AUTOMATICO("automático");

    private final String etiqueta;

    OrigenReporte(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    public String etiqueta() {
        return etiqueta;
    }
}
