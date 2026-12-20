package com.covinoc.wolkvox.error;

/**
 * Excepción base de la aplicación. El mensaje siempre debe ser entendible por el usuario
 * (se muestra tal cual en la consola); el detalle técnico va en la causa y en el log.
 */
public class AlertasException extends Exception {

    public AlertasException(String mensaje) {
        super(mensaje);
    }

    public AlertasException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
