package com.alertas.wolkvox.api;

import com.alertas.wolkvox.config.ConfigAlertas;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.time.Clock;
import java.time.LocalDateTime;

/** Datos generales para la página (zona horaria y hora del servidor). */
@Path("/api/info")
@Produces(MediaType.APPLICATION_JSON)
public class InfoRecurso {

    public record Info(String zonaHoraria, LocalDateTime horaServidor) {
    }

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    @GET
    public Info info() {
        return new Info(config.zonaHoraria(), LocalDateTime.now(reloj));
    }
}
