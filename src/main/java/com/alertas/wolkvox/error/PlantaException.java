package com.alertas.wolkvox.error;

/** No se pudo leer la planta activa (archivo inexistente, columnas faltantes, Excel dañado...). */
public class PlantaException extends AlertasException {

    public PlantaException(String mensaje) {
        super(mensaje);
    }

    public PlantaException(String mensaje, Throwable causa) {
        super(mensaje, causa);
    }
}
