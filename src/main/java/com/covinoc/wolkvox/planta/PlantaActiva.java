package com.covinoc.wolkvox.planta;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.util.Textos;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Planta activa de la campaña ya cargada: permite buscar el coordinador de un agente por ID (o por nombre). */
public final class PlantaActiva {

    private final Map<String, Asignacion> porId;
    private final Map<String, Asignacion> porNombre;
    private final List<String> advertencias;
    private final List<Asignacion> asignaciones;

    public PlantaActiva(Collection<Asignacion> asignaciones, List<String> advertencias) {
        this.porId = new LinkedHashMap<>();
        this.porNombre = new LinkedHashMap<>();
        for (Asignacion a : asignaciones) {
            porId.putIfAbsent(a.idAgente().trim(), a);
            if (!a.nombreAgente().isEmpty()) {
                porNombre.putIfAbsent(Textos.normalizar(a.nombreAgente()), a);
            }
        }
        this.advertencias = List.copyOf(advertencias);
        this.asignaciones = List.copyOf(porId.values());
    }

    /** Agentes de la planta (uno por ID). */
    public List<Asignacion> asignaciones() {
        return asignaciones;
    }

    public static PlantaActiva vacio() {
        return new PlantaActiva(List.of(), List.of());
    }

    /** Busca por agent_id; si no aparece, intenta por nombre (sin tildes ni mayúsculas). */
    public Optional<Asignacion> buscar(Agente agente) {
        Asignacion porIdAgente = porId.get(agente.id().trim());
        if (porIdAgente != null) {
            return Optional.of(porIdAgente);
        }
        if (Textos.vacio(agente.nombre())) {
            return Optional.empty();
        }
        return Optional.ofNullable(porNombre.get(Textos.normalizar(agente.nombre())));
    }

    public int tamano() {
        return porId.size();
    }

    /** Número de coordinadores distintos. */
    public long coordinadores() {
        return porId.values().stream()
                .map(a -> a.coordinador().tieneCorreo() ? a.coordinador().correo().toLowerCase()
                        : Textos.normalizar(a.coordinador().nombre()))
                .distinct().count();
    }

    /** Avisos encontrados al leer (filas sin coordinador, error de la base de datos...). */
    public List<String> advertencias() {
        return advertencias;
    }
}
