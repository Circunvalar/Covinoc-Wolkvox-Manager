package com.covinoc.wolkvox.fuente;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.error.AlertasException;

import java.util.List;

/** De dónde salen los agentes en tiempo real (la API de Wolkvox, o un archivo para pruebas). */
public interface FuenteAgentes {

    List<Agente> obtenerAgentes() throws AlertasException, InterruptedException;

    /** Texto corto para mostrar en consola, ej. "API Wolkvox (wv0000.wolkvox.com)". */
    String descripcion();
}
