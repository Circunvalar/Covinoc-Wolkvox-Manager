package com.covinoc.wolkvox.desconexiones;

import java.time.LocalDateTime;

/**
 * Una fila del reporte Login - Logout de Wolkvox (reports_manager.php?api=agent_7): el agente
 * inició sesión hoy. Hay una fila por agente y día.
 *
 * @param logout última salida; para quien sigue conectado Wolkvox pone una hora cercana a la consulta
 */
public record SesionDia(String agenteId, String nombre, String documento, LocalDateTime login, LocalDateTime logout) {
}
