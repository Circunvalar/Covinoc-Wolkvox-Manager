package com.alertas.wolkvox.planta;

/**
 * Una persona de la planta activa tal como está en la base analítica (solo las columnas que se usan).
 *
 * @param extension extensión de Wolkvox según la tabla; vacía en ACTIVITY y SEP (se cruza por documento)
 */
public record PersonaBase(String documento, String nombre, String extension, String coordinador, String vehiculo,
                          String estado) {

    public PersonaBase {
        documento = limpiar(documento);
        nombre = limpiar(nombre);
        extension = limpiar(extension);
        coordinador = limpiar(coordinador);
        vehiculo = limpiar(vehiculo);
        estado = limpiar(estado);
    }

    private static String limpiar(String s) {
        return s == null ? "" : s.trim();
    }
}
