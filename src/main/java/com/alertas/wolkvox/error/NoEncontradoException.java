package com.alertas.wolkvox.error;

/** El recurso pedido no existe (404). */
public class NoEncontradoException extends RuntimeException {

    public NoEncontradoException(String mensaje) {
        super(mensaje);
    }
}
