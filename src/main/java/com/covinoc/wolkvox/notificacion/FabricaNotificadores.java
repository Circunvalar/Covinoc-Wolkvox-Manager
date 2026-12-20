package com.covinoc.wolkvox.notificacion;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.notificacion.teams.TeamsNotificador;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta;
import com.covinoc.wolkvox.tarjeta.ServicioTarjeta;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Duration;
import java.util.List;

/**
 * Decide por qué canales se avisa. Hoy solo Teams; para agregar otro canal (correo, Slack...)
 * se crea otra implementación de {@link Notificador} y se agrega aquí.
 */
@ApplicationScoped
public class FabricaNotificadores {

    @Inject
    ServicioTarjeta tarjetas;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    ConfigAlertas config;

    public List<Notificador> para(String webhook, PlantillaTarjeta plantilla) {
        return List.of(teams(webhook, plantilla));
    }

    public TeamsNotificador teams(String webhook, PlantillaTarjeta plantilla) {
        // Se vuelve a validar el destino guardado por si cambiaron los dominios permitidos
        return new TeamsNotificador(destinos.validarWebhook(webhook),
                resumen -> tarjetas.renderizar(plantilla, resumen).bytes(),
                Duration.ofSeconds(config.teams().timeoutSegundos()), conector.http());
    }
}
