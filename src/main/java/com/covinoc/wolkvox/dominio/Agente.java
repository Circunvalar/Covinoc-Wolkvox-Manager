package com.covinoc.wolkvox.dominio;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Agente tal como lo reporta Wolkvox en tiempo real.
 *
 * @param segundosEnEstado tiempo en el estado actual, o -1 si no vino
 * @param datos            el objeto JSON completo, para reglas sobre cualquier campo y para el Excel
 */
public record Agente(String id, String nombre, String estado, long segundosEnEstado, JsonNode datos) {

    /** Nombre para mostrar: el nombre, o el ID si Wolkvox no lo trae. */
    public String nombreVisible() {
        return nombre == null || nombre.isBlank() ? id : nombre;
    }
}
