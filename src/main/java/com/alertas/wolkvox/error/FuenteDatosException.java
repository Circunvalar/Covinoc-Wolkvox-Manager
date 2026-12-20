package com.alertas.wolkvox.error;

/** No se pudieron obtener los agentes (red, token, respuesta inválida de Wolkvox...). */
public class FuenteDatosException extends AlertasException {

    public FuenteDatosException(String mensaje) {
        super(mensaje);
    }

    public FuenteDatosException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
