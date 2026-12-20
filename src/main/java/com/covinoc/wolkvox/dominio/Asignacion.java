package com.covinoc.wolkvox.dominio;

import java.util.List;

/**
 * Fila de la planta activa: a qué coordinador pertenece un agente y qué skills tiene.
 *
 * @param nombreAgente nombre según la planta activa (puede estar vacío)
 * @param coordinador  coordinador responsable; es la única persona que se etiqueta en la alerta
 * @param skills       skills del agente según la planta activa (puede estar vacía)
 */
public record Asignacion(String idAgente, String nombreAgente, Contacto coordinador, List<String> skills) {

    public Asignacion {
        nombreAgente = nombreAgente == null ? "" : nombreAgente.trim();
        skills = skills == null ? List.of() : List.copyOf(skills);
    }

    public Asignacion(String idAgente, String nombreAgente, Contacto coordinador) {
        this(idAgente, nombreAgente, coordinador, List.of());
    }
}
