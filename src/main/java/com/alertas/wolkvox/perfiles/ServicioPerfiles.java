package com.alertas.wolkvox.perfiles;

import com.alertas.wolkvox.error.NoEncontradoException;
import com.alertas.wolkvox.error.ValidacionException;
import com.alertas.wolkvox.persistencia.Operacion;
import com.alertas.wolkvox.persistencia.PerfilAlertas;
import com.alertas.wolkvox.persistencia.SkillOperacion;
import com.alertas.wolkvox.reglas.ServicioReglas;
import com.alertas.wolkvox.reglas.ServicioReglas.ReglaDto;
import com.alertas.wolkvox.reglas.ServicioReglas.ReglasOperacion;
import com.alertas.wolkvox.seguridad.Auditoria;
import com.alertas.wolkvox.skills.ServicioSkills;
import com.alertas.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Perfiles de alertas: cada operación (campaña) tiene exactamente {@value #CANTIDAD} perfiles para
 * cambiar rápido entre configuraciones. Un perfil guarda las reglas, las skills seleccionadas y si
 * se envía a Teams. No se pueden crear ni borrar perfiles; solo guardarlos, renombrarlos y aplicarlos.
 */
@ApplicationScoped
public class ServicioPerfiles {

    public static final int CANTIDAD = 3;

    @Inject
    ServicioReglas reglas;

    @Inject
    ServicioSkills skills;

    @Inject
    Auditoria auditoria;

    @Inject
    ObjectMapper mapper;

    @Inject
    Clock reloj;

    /** Lo que guarda un perfil. */
    public record ContenidoPerfil(List<ReglaDto> estados, List<ReglaDto> metricas) {
    }

    /**
     * @param activo si la configuración actual de la operación es la de este perfil
     */
    public record VistaPerfil(int numero, String nombre, boolean configurado, boolean activo, int reglasEstados,
                              int reglasMetricas, int reglasActivas, List<String> skills, boolean enviarTeams,
                              LocalDateTime actualizadoEn, String actualizadoPor) {
    }

    public record PerfilesOperacion(List<VistaPerfil> perfiles, Integer activo) {
    }

    @Transactional
    public PerfilesOperacion listar(long operacionId) {
        Operacion op = operacion(operacionId);
        List<VistaPerfil> vistas = new ArrayList<>();
        for (PerfilAlertas p : asegurar(operacionId)) {
            vistas.add(vista(p, op));
        }
        return new PerfilesOperacion(vistas, op.perfilActivo);
    }

    /** Guarda la configuración actual (reglas, skills, Teams) en el perfil y lo deja activo. */
    @Transactional
    public PerfilesOperacion guardarActual(long operacionId, int numero, String nombre) {
        Operacion op = operacion(operacionId);
        PerfilAlertas p = perfil(operacionId, numero);
        ReglasOperacion actuales = reglas.obtener(operacionId);
        p.nombre = nombre == null || nombre.isBlank() ? p.nombre : validarNombre(nombre);
        p.reglasJson = aJson(new ContenidoPerfil(actuales.estados(), actuales.metricas()));
        p.skills = String.join("\n", SkillOperacion.seleccionadas(operacionId));
        p.enviarTeams = op.enviarTeams;
        p.configurado = true;
        p.actualizadoEn = LocalDateTime.now(reloj);
        p.actualizadoPor = auditoria.usuario();
        op.perfilActivo = numero;
        auditoria.registrar("guardar-perfil", "operacion=" + op.id + " (" + op.nombre + ") perfil=" + numero
                + " (" + p.nombre + ")");
        return listar(operacionId);
    }

    /** Aplica el perfil: reemplaza las reglas, las skills seleccionadas y el envío a Teams. */
    @Transactional
    public PerfilesOperacion aplicar(long operacionId, int numero) {
        Operacion op = operacion(operacionId);
        PerfilAlertas p = perfil(operacionId, numero);
        if (!p.configurado) {
            throw new ValidacionException("El perfil '" + p.nombre + "' está vacío: primero guarda en él una configuración.");
        }
        ContenidoPerfil contenido = desdeJson(p.reglasJson);
        reglas.guardar(operacionId, new ReglasOperacion(contenido.estados(), contenido.metricas(), List.of(), List.of()));
        skills.aplicarSeleccion(operacionId, Textos.separarLista(p.skills), auditoria.usuario());
        op.enviarTeams = p.enviarTeams;
        op.perfilActivo = numero;
        op.actualizadaPor = auditoria.usuario();
        auditoria.registrar("aplicar-perfil", "operacion=" + op.id + " (" + op.nombre + ") perfil=" + numero
                + " (" + p.nombre + ")");
        return listar(operacionId);
    }

    @Transactional
    public PerfilesOperacion renombrar(long operacionId, int numero, String nombre) {
        operacion(operacionId);
        PerfilAlertas p = perfil(operacionId, numero);
        p.nombre = validarNombre(nombre);
        auditoria.registrar("renombrar-perfil", "operacion=" + operacionId + " perfil=" + numero + " nombre=" + p.nombre);
        return listar(operacionId);
    }

    /** Crea los perfiles que falten (siempre hay exactamente {@value #CANTIDAD}). */
    private List<PerfilAlertas> asegurar(long operacionId) {
        List<PerfilAlertas> existentes = PerfilAlertas.deOperacion(operacionId);
        if (existentes.size() >= CANTIDAD) {
            return existentes;
        }
        for (int n = 1; n <= CANTIDAD; n++) {
            final int numero = n;
            if (existentes.stream().noneMatch(p -> p.numero == numero)) {
                PerfilAlertas p = new PerfilAlertas();
                p.operacionId = operacionId;
                p.numero = numero;
                p.nombre = "Perfil " + numero;
                p.configurado = false;
                p.enviarTeams = true;
                p.persist();
            }
        }
        return PerfilAlertas.deOperacion(operacionId);
    }

    private PerfilAlertas perfil(long operacionId, int numero) {
        if (numero < 1 || numero > CANTIDAD) {
            throw new ValidacionException("Cada operación tiene solo " + CANTIDAD + " perfiles (del 1 al " + CANTIDAD + ").");
        }
        asegurar(operacionId);
        return PerfilAlertas.buscar(operacionId, numero);
    }

    private VistaPerfil vista(PerfilAlertas p, Operacion op) {
        ContenidoPerfil c = p.configurado ? desdeJson(p.reglasJson) : new ContenidoPerfil(List.of(), List.of());
        int activas = (int) (c.estados().stream().filter(ReglaDto::activa).count()
                + c.metricas().stream().filter(ReglaDto::activa).count());
        return new VistaPerfil(p.numero, p.nombre, p.configurado, op.perfilActivo != null && op.perfilActivo == p.numero,
                c.estados().size(), c.metricas().size(), activas, Textos.separarLista(p.skills), p.enviarTeams,
                p.actualizadoEn, p.actualizadoPor);
    }

    private static String validarNombre(String nombre) {
        String n = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (n.isEmpty() || n.length() > 60) {
            throw new ValidacionException("El nombre del perfil debe tener entre 1 y 60 caracteres.");
        }
        return n;
    }

    private String aJson(ContenidoPerfil c) {
        try {
            return mapper.writeValueAsString(c);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private ContenidoPerfil desdeJson(String json) {
        if (json == null || json.isBlank()) {
            return new ContenidoPerfil(List.of(), List.of());
        }
        try {
            ContenidoPerfil c = mapper.readValue(json, ContenidoPerfil.class);
            return new ContenidoPerfil(c.estados() == null ? List.of() : c.estados(),
                    c.metricas() == null ? List.of() : c.metricas());
        } catch (JsonProcessingException e) {
            throw new ValidacionException("El perfil guardado está dañado; vuelve a guardarlo.");
        }
    }

    private static Operacion operacion(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + id + ".");
        }
        return op;
    }
}
