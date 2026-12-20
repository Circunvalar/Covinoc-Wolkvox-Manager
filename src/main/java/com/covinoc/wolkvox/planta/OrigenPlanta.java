package com.covinoc.wolkvox.planta;

/** De dónde se toma la planta activa de una operación. */
public enum OrigenPlanta {
    /** Excel que se sube por la página (el modo actual). */
    ARCHIVO,
    /** Consulta a la base de datos Postgres configurada en el .env. */
    BASE_DATOS
}
