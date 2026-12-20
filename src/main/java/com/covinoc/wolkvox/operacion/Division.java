package com.covinoc.wolkvox.operacion;

import java.util.Locale;
import java.util.Optional;

/**
 * División de la empresa a la que pertenece una campaña. Cada división tiene su propia tabla de
 * planta activa en la base de datos analítica (schema control_operativo), que solo se lee.
 */
public enum Division {
    /** Trae la extensión de Wolkvox en la tabla. */
    ASSET("cop_2_1_personal_asset", "EXTENSIÓN WOLKVOX"),
    /** Sin extensión de Wolkvox: se cruza el DOCUMENTO con la API de agentes de Wolkvox. */
    ACTIVITY("cop_2_1_personal_activity", null),
    /** Sin extensión de Wolkvox: se cruza el DOCUMENTO con la API de agentes de Wolkvox. */
    SEP("cop_2_1_personal_sep", null);

    private final String tablaPlanta;
    private final String columnaExtension;

    Division(String tablaPlanta, String columnaExtension) {
        this.tablaPlanta = tablaPlanta;
        this.columnaExtension = columnaExtension;
    }

    /** Columna con la extensión de Wolkvox, o vacío si hay que cruzar por documento con Wolkvox. */
    public Optional<String> columnaExtension() {
        return Optional.ofNullable(columnaExtension);
    }

    public boolean cruzaPorDocumento() {
        return columnaExtension == null;
    }

    /** Tabla de la planta activa de la división (schema control_operativo). */
    public String tablaPlanta() {
        return tablaPlanta;
    }

    /** Lee el valor que llega de la página; vacío si no es una división conocida. */
    public static Optional<Division> leer(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(valor.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
