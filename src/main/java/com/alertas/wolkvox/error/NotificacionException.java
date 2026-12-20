package com.alertas.wolkvox.error;

/** No se pudo enviar la alerta por un canal (Teams u otro). */
public class NotificacionException extends AlertasException {

    public NotificacionException(String mensaje) {
        super(mensaje);
    }

    public NotificacionException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
