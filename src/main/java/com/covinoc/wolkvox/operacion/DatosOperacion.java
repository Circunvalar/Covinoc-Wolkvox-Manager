package com.covinoc.wolkvox.operacion;

/**
 * Datos de una operación que llegan del formulario.
 * <p>
 * Al editar, {@code token} y {@code webhookTeams} vacíos significan "no cambiar" (la página
 * nunca recibe los valores guardados). {@code quitarWebhook} borra el enlace de Teams.
 *
 * @param division ASSET, ACTIVITY o SEP; obligatoria al crear, al editar vacía significa "no cambiar"
 * @param version versión que tenía la página al abrir el formulario (evita pisar cambios de otro)
 */
public record DatosOperacion(
        String nombre,
        String division,
        String vehiculo,
        String servidorWolkvox,
        String token,
        String webhookTeams,
        Boolean quitarWebhook,
        Integer periodicidadMinutos,
        Boolean activa,
        Boolean enviarTeams,
        Boolean incluirTodosLosAgentes,
        String coordinadorDefectoNombre,
        String coordinadorDefectoCorreo,
        Long version) {
}
