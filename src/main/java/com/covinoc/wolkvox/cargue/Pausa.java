package com.covinoc.wolkvox.cargue;

import java.time.Duration;

/** Espera entre envíos a Wolkvox (en pruebas no duerme). */
@FunctionalInterface
public interface Pausa {
    void esperar(Duration duracion) throws InterruptedException;
}
