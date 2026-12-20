package com.covinoc.wolkvox.dominio;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Resultado de una ejecución del reporte.
 *
 * @param reporteId      id en el historial (null si no se guardó, ej. OMITIDO)
 * @param solicitadoPor  correo de quien pidió el reporte manual, o "sistema" si es automático
 * @param excelNombre    nombre del Excel generado, o null si no se pudo generar
 * @param notificaciones canales a los que se envió la alerta (ej. "Teams")
 * @param problemas      pasos que fallaron sin detener el reporte (Excel, Teams)
 * @param advertencias   avisos informativos (planta activa incompleta, sin reglas...)
 * @param motivoError    motivo por el que no se pudo hacer el reporte (solo si estado = ERROR u OMITIDO)
 */
public record ResultadoReporte(
        Long reporteId,
        long operacionId,
        String operacion,
        OrigenReporte origen,
        String solicitadoPor,
        LocalDateTime inicio,
        long duracionMs,
        Estado estado,
        int agentes,
        int alertas,
        String excelNombre,
        List<String> notificaciones,
        List<String> problemas,
        List<String> advertencias,
        String motivoError) {

    public enum Estado {
        /** Todo salió bien. */
        EXITO,
        /** Salió bien, pero hay avisos que conviene revisar. */
        EXITO_CON_ADVERTENCIAS,
        /** Se consultó Wolkvox, pero falló el Excel o el envío de la alerta. */
        PARCIAL,
        /** No se pudo hacer el reporte. */
        ERROR,
        /** No se ejecutó porque ya había otro reporte en curso. */
        OMITIDO
    }

    public ResultadoReporte {
        notificaciones = List.copyOf(notificaciones);
        problemas = List.copyOf(problemas);
        advertencias = List.copyOf(advertencias);
    }

    public ResultadoReporte conId(Long id) {
        return new ResultadoReporte(id, operacionId, operacion, origen, solicitadoPor, inicio, duracionMs, estado, agentes, alertas,
                excelNombre, notificaciones, problemas, advertencias, motivoError);
    }
}
