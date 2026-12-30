package com.covinoc.wolkvox.cargue;

/**
 * Resultado de un envío a Wolkvox. {@link Rechazado}: Wolkvox dijo que no (o no se alcanzó a enviar):
 * se puede reintentar. {@link DatosRechazados}: Wolkvox revisó los registros y no aceptó algunos o
 * ninguno por sus datos: reintentar no lo arregla. {@link Incierto}: no se sabe si Wolkvox lo aplicó:
 * no se reintenta solo, para no duplicar registros.
 */
public sealed interface ResultadoEnvio {

    record Confirmado(int registros) implements ResultadoEnvio {
    }

    record Rechazado(String motivo) implements ResultadoEnvio {
    }

    record Incierto(String motivo) implements ResultadoEnvio {
    }

    /** Wolkvox aceptó {@code aceptados} y rechazó {@code rechazados}; {@code motivo} resume sus errores (sin datos de clientes). */
    record DatosRechazados(int aceptados, int rechazados, String motivo) implements ResultadoEnvio {
    }
}
