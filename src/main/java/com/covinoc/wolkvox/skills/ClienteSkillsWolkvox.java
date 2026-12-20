package com.covinoc.wolkvox.skills;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.fuente.WolkvoxApiFuente;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.util.ErroresRed;
import com.covinoc.wolkvox.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Consulta las skills en la API de Wolkvox con el mismo servidor y token de la operación.
 * <p>
 * Las URL se configuran (alertas.wolkvox.url-skills-agente / url-skills-skill) porque dependen
 * de la API que tenga habilitada cada empresa en Wolkvox. Si no están configuradas, las skills
 * se toman de la planta activa o del campo de tiempo real.
 */
@ApplicationScoped
public class ClienteSkillsWolkvox {

    private static final Logger LOG = Logger.getLogger(ClienteSkillsWolkvox.class);

    @Inject
    ConfigAlertas config;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ValidadorDestinos destinos;

    public boolean consultaPorAgenteDisponible() {
        return plantilla(config.wolkvox().urlSkillsAgente()).isPresent();
    }

    public boolean consultaPorSkillDisponible() {
        return plantilla(config.wolkvox().urlSkillsSkill()).isPresent();
    }

    /** Skills de un agente, o vacío si no está configurada la consulta por agente. */
    public Optional<List<String>> skillsDeAgente(String servidor, String token, String idAgente)
            throws FuenteDatosException, InterruptedException {
        Optional<String> plantilla = plantilla(config.wolkvox().urlSkillsAgente());
        if (plantilla.isEmpty()) {
            return Optional.empty();
        }
        String cuerpo = get(destinos.urlSkills(plantilla.get(), servidor, "{agente}", idAgente), token);
        return Optional.of(parser().skills(cuerpo));
    }

    /** IDs de los agentes que tienen la skill, o vacío si no está configurada la consulta por skill. */
    public Optional<List<String>> agentesDeSkill(String servidor, String token, String skill)
            throws FuenteDatosException, InterruptedException {
        Optional<String> plantilla = plantilla(config.wolkvox().urlSkillsSkill());
        if (plantilla.isEmpty()) {
            return Optional.empty();
        }
        String cuerpo = get(destinos.urlSkills(plantilla.get(), servidor, "{skill}", skill), token);
        return Optional.of(parser().agentes(cuerpo));
    }

    private ParserSkills parser() {
        return new ParserSkills(config.wolkvox().camposNombreSkill(), config.wolkvox().camposAgenteSkill());
    }

    private static Optional<String> plantilla(Optional<String> valor) {
        return valor.map(String::trim).filter(s -> !s.isEmpty());
    }

    private String get(URI uri, String token) throws FuenteDatosException, InterruptedException {
        Duration timeout = Duration.ofSeconds(config.wolkvox().timeoutSegundos());
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .header("wolkvox-token", token)
                .header("Accept", "application/json")
                .GET()
                .build();
        ReentrantLock candado = WolkvoxApiFuente.candado(token);
        candado.lockInterruptibly();
        HttpResponse<String> respuesta;
        try {
            LOG.debugf("Consultando skills: %s", uri);
            respuesta = conector.http().send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new FuenteDatosException(ErroresRed.describir(e, "Wolkvox", uri, timeout,
                    "Revisa el servidor de Wolkvox de la operación."), e);
        } finally {
            candado.unlock();
        }
        if (respuesta.statusCode() != 200) {
            LOG.warnf("Skills: Wolkvox respondió HTTP %d: %s", respuesta.statusCode(), Textos.recortar(respuesta.body(), 500));
            throw new FuenteDatosException("Wolkvox respondió HTTP " + respuesta.statusCode()
                    + " a la consulta de skills. Revisa alertas.wolkvox.url-skills-* y el token de la operación.");
        }
        return respuesta.body();
    }
}
