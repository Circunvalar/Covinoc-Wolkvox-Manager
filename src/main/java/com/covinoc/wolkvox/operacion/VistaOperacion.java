package com.covinoc.wolkvox.operacion;

import com.covinoc.wolkvox.dominio.ResultadoReporte;
import com.covinoc.wolkvox.planta.OrigenPlanta;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Operación tal como se muestra en la página. Los datos sensibles van ocultos: el token solo
 * muestra sus últimos 4 caracteres y el enlace de Teams solo su dominio.
 */
public record VistaOperacion(
        long id,
        String nombre,
        Division division,
        String vehiculo,
        boolean activa,
        int periodicidadMinutos,
        String servidorWolkvox,
        String tokenOculto,
        boolean tieneWebhook,
        String webhookOculto,
        boolean enviarTeams,
        boolean incluirTodosLosAgentes,
        String coordinadorDefectoNombre,
        String coordinadorDefectoCorreo,
        LocalDateTime proximoReporte,
        UltimoReporte ultimoReporte,
        long reglasActivas,
        long agentesPlanta,
        LocalDateTime plantaCargadoEn,
        OrigenPlanta plantaOrigen,
        List<String> skillsSeleccionadas,
        String perfilActivo,
        Campanas campanas,
        long carguesHoy,
        LocalDateTime actualizadaEn,
        String actualizadaPor,
        long version) {

    /** Campañas registradas y cuántas ya tienen exporte de hoy (el último no falló). */
    public record Campanas(int total, int exportadasHoy) {
    }

    public record UltimoReporte(long id, ResultadoReporte.Estado estado, LocalDateTime inicio, int alertas,
                                String motivoError) {
    }
}
