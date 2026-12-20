package com.alertas.wolkvox.config;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import java.time.Clock;
import java.time.ZoneId;

/** Reloj de la aplicación en la zona horaria configurada (los servidores en la nube suelen estar en UTC). */
@ApplicationScoped
public class Relojes {

    @Produces
    @Singleton
    Clock reloj(ConfigAlertas config) {
        return Clock.system(ZoneId.of(config.zonaHoraria()));
    }
}
