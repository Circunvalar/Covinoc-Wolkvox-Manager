package com.alertas.wolkvox.planta;

/**
 * Nombres de los encabezados del Excel de la planta activa (se comparan sin tildes ni mayúsculas).
 * Se configuran por operación, así cada una puede usar su planta activa tal como ya lo tiene.
 */
public record ColumnasPlanta(String idAgente, String nombreAgente, String coordinador, String correoCoordinador,
                             String skills) {

    public static final ColumnasPlanta POR_DEFECTO =
            new ColumnasPlanta("ID Agente", "Nombre Agente", "Coordinador", "Correo Coordinador", "Skills");
}
