package com.covinoc.wolkvox.avance;

/**
 * Cómo se cargó la base preview: asignada (cada registro tiene su agente) o free (cualquier agente
 * toma cualquier registro). DETECTAR: es asignada si hay registros sin gestionar (CLEAN) que ya
 * traen agente; si no, es free.
 */
public enum ModoAvance {
    DETECTAR, ASIGNADA, FREE;

    public static ModoAvance desde(String texto) {
        if (texto == null || texto.isBlank()) {
            return DETECTAR;
        }
        try {
            return valueOf(texto.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return DETECTAR;
        }
    }
}
