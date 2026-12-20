package com.alertas.wolkvox.notificacion;

import com.alertas.wolkvox.error.NotificacionException;

/**
 * Canal por el que se envía la alerta. Hoy existe {@code TeamsNotificador}; para agregar otro
 * canal (correo, Slack, WhatsApp...) basta con implementar esta interfaz y registrarlo en
 * {@code FabricaNotificadores}.
 */
public interface Notificador {

    /** Nombre corto para mostrar, ej. "Teams". */
    String nombre();

    void notificar(ResumenAlertas resumen) throws NotificacionException, InterruptedException;
}
