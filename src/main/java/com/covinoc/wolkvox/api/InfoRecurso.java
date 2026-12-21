package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.config.ConfigAlertas;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Clock;
import java.time.LocalDateTime;

/** Datos generales para la página (versión, zona horaria y hora del servidor). */
@Path("/api/info")
@Produces(MediaType.APPLICATION_JSON)
public class InfoRecurso {

    public record Info(String version, String zonaHoraria, LocalDateTime horaServidor) {
    }

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    /** La versión del pom.xml: se sube en cada entrega (ver CHANGELOG.md). */
    @ConfigProperty(name = "quarkus.application.version")
    String version;

    @GET
    public Info info() {
        return new Info(version, config.zonaHoraria(), LocalDateTime.now(reloj));
    }
}
