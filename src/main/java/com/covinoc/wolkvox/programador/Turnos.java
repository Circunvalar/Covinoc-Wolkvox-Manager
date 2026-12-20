package com.covinoc.wolkvox.programador;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Cálculo de los turnos de los reportes automáticos: múltiplos de la periodicidad contados
 * desde la medianoche. Con 15 minutos: 00:00, 00:15, 00:30, 00:45, 01:00...
 * <p>
 * Los reportes manuales NO mueven los turnos: si se hace uno manual a las 15:02, el siguiente
 * automático sigue siendo a las 15:15.
 */
public final class Turnos {

    public static final int PERIODICIDAD_MINIMA = 5;
    private static final int MINUTOS_DIA = 24 * 60;

    private Turnos() {
    }

    /**
     * Primer turno estrictamente posterior a {@code desde}.
     * Ej. con 15 min: 15:02 → 15:15; 15:15:00 → 15:30; 23:50 → 00:00 del día siguiente.
     */
    public static LocalDateTime siguienteTurno(LocalDateTime desde, int periodicidadMinutos) {
        LocalDateTime medianoche = desde.toLocalDate().atStartOfDay();
        long segundosDelDia = Duration.between(medianoche, desde).getSeconds();
        long periodo = periodicidadMinutos * 60L;
        return medianoche.plusSeconds((segundosDelDia / periodo + 1) * periodo);
    }

    /**
     * La periodicidad debe dividir exacto las 24 horas para que los reportes caigan siempre en
     * las mismas horas del reloj.
     *
     * @return null si es válida, o el motivo
     */
    public static String errorPeriodicidad(int minutos) {
        if (minutos < PERIODICIDAD_MINIMA) {
            return "La periodicidad mínima es " + PERIODICIDAD_MINIMA
                    + " minutos (Wolkvox recomienda no consultar más seguido).";
        }
        if (minutos > MINUTOS_DIA || MINUTOS_DIA % minutos != 0) {
            return minutos + " minutos no divide exacto las 24 horas, así que los reportes no caerían siempre a "
                    + "la misma hora. Usa por ejemplo 5, 10, 15, 20, 30 o 60.";
        }
        return null;
    }
}
