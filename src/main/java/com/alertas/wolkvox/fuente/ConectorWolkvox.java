package com.alertas.wolkvox.fuente;

import com.alertas.wolkvox.config.ConfigAlertas;
import com.alertas.wolkvox.dominio.Agente;
import com.alertas.wolkvox.error.FuenteDatosException;
import com.alertas.wolkvox.seguridad.ValidadorDestinos;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;

/**
 * Punto de entrada a Wolkvox. Arma la fuente de agentes de cada operación con su servidor y
 * token; el cliente HTTP se comparte entre todas las operaciones.
 */
@ApplicationScoped
public class ConectorWolkvox {

    @Inject
    ConfigAlertas config;

    @Inject
    ValidadorDestinos destinos;

    private HttpClient http;
    private ParserRespuestaWolkvox parser;

    @PostConstruct
    void iniciar() {
        http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        parser = new ParserRespuestaWolkvox(config.wolkvox().campoTiempoEstado());
    }

    public WolkvoxApiFuente fuente(String servidor, String token) {
        return new WolkvoxApiFuente(destinos.urlWolkvox(servidor), token,
                Duration.ofSeconds(config.wolkvox().timeoutSegundos()), parser, http);
    }

    public List<Agente> obtenerAgentes(String servidor, String token) throws FuenteDatosException, InterruptedException {
        return fuente(servidor, token).obtenerAgentes();
    }

    /** Cliente HTTP compartido (también para Teams). Sin redirecciones automáticas, por seguridad. */
    public HttpClient http() {
        return http;
    }
}
