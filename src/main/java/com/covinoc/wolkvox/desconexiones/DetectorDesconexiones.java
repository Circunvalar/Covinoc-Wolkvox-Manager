package com.covinoc.wolkvox.desconexiones;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Quién está desconectado (RF-ALE-24, RF-ALE-25): la planta del día son los agentes que
 * iniciaron sesión hoy (reporte Login - Logout). Si uno no aparece en el tiempo real, está
 * desconectado desde su logout.
 */
public final class DetectorDesconexiones {

    /** Un agente de la planta del día que no está conectado. */
    public record Desconectado(SesionDia sesion, long minutos) {
    }

    private DetectorDesconexiones() {
    }

    /**
     * @param conectados agent_id de los agentes que vienen en el tiempo real
     * @return los desconectados, del que lleva más tiempo al que menos
     */
    public static List<Desconectado> detectar(List<SesionDia> plantaDelDia, Set<String> conectados, LocalDateTime ahora) {
        List<Desconectado> resultado = new ArrayList<>();
        for (SesionDia s : plantaDelDia) {
            if (s.agenteId() == null || s.logout() == null || conectados.contains(s.agenteId().trim())) {
                continue;
            }
            long minutos = Math.max(0, Duration.between(s.logout(), ahora).toMinutes());
            resultado.add(new Desconectado(s, minutos));
        }
        resultado.sort(Comparator.comparingLong(Desconectado::minutos).reversed());
        return resultado;
    }
}
