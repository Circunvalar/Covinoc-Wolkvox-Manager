package com.covinoc.wolkvox.desconexiones;

import com.covinoc.wolkvox.dominio.Agente;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Quién está desconectado (RF-ALE-24, RF-ALE-25), solo con el tiempo real de los reportes: quien se
 * vio conectado hoy y no aparece en este reporte suma una ausencia. Si vuelve a aparecer, sus
 * ausencias vuelven a cero. No importa cuánto tiempo pase entre reportes.
 */
public final class DetectorDesconexiones {

    /** Un agente visto hoy: el último reporte en que apareció y cuántos reportes seguidos lleva sin aparecer. */
    public record Visto(String agenteId, String nombre, LocalDateTime primeraVez, LocalDateTime ultimaVez, int ausencias) {
    }

    /** Todos los vistos hoy, ya actualizados con este reporte, y los que no aparecen en él. */
    public record Resultado(List<Visto> vistos, List<Visto> desconectados) {
    }

    private DetectorDesconexiones() {
    }

    /**
     * @param previos    los vistos hoy hasta el reporte anterior (por agent_id)
     * @param conectados los agentes de este tiempo real
     * @return desconectados del que lleva más reportes sin aparecer al que menos
     */
    public static Resultado registrar(Map<String, Visto> previos, List<Agente> conectados, LocalDateTime ahora) {
        Map<String, Visto> vistos = new LinkedHashMap<>(previos);
        Map<String, Agente> ahoraConectados = new LinkedHashMap<>();
        for (Agente a : conectados) {
            if (a.id() != null && !a.id().isBlank()) {
                ahoraConectados.putIfAbsent(a.id().trim(), a);
            }
        }
        List<Visto> desconectados = new ArrayList<>();
        for (Visto v : previos.values()) {
            if (!ahoraConectados.containsKey(v.agenteId())) {
                Visto ausente = new Visto(v.agenteId(), v.nombre(), v.primeraVez(), v.ultimaVez(), v.ausencias() + 1);
                vistos.put(v.agenteId(), ausente);
                desconectados.add(ausente);
            }
        }
        ahoraConectados.forEach((id, a) -> {
            Visto antes = previos.get(id);
            vistos.put(id, new Visto(id, a.nombre(), antes == null ? ahora : antes.primeraVez(), ahora, 0));
        });
        desconectados.sort(Comparator.comparingInt(Visto::ausencias).reversed()
                .thenComparing(Visto::ultimaVez));
        return new Resultado(List.copyOf(vistos.values()), desconectados);
    }
}
