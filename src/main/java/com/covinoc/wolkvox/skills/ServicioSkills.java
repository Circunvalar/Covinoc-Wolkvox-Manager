package com.covinoc.wolkvox.skills;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.persistencia.SkillAgente;
import com.covinoc.wolkvox.persistencia.SkillOperacion;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.planta.ServicioPlanta;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Skills de los agentes de cada operación: el filtro principal de las alertas.
 * <ul>
 *   <li><b>Mapear</b>: consulta en Wolkvox las skills de cada agente de la planta activa.</li>
 *   <li><b>Buscar</b>: alguien escribe una skill, se buscan sus agentes y queda como filtro.</li>
 *   <li><b>Seleccionar</b>: qué skills se reportan (se pueden elegir varias).</li>
 * </ul>
 */
@ApplicationScoped
public class ServicioSkills {

    private static final Logger LOG = Logger.getLogger(ServicioSkills.class);
    private static final int MAX_AGENTES_MAPEO = 3000;
    private static final int MAX_SELECCIONADAS = 50;

    @Inject
    ClienteSkillsWolkvox cliente;

    @Inject
    ServicioPlanta planta;

    @Inject
    CifradoSecretos cifrado;

    @Inject
    Auditoria auditoria;

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    /**
     * @param registrada     si ya está guardada en la operación (las de la planta aparecen aunque no)
     * @param agentesPlanta  agentes de la planta activa que la tienen en su columna de skills
     * @param agentesWolkvox agentes que Wolkvox dijo que la tienen
     */
    public record SkillVista(String nombre, boolean seleccionada, boolean registrada, long agentesPlanta,
                             long agentesWolkvox, LocalDateTime registradaEn, String registradaPor) {
    }

    public record EstadoSkills(List<SkillVista> skills, List<String> seleccionadas, boolean consultaPorAgente,
                               boolean consultaPorSkill, String campoTiempoReal, long agentesPlanta,
                               long agentesConSkills, List<String> avisos) {
    }

    public record ResultadoBusqueda(String skill, boolean encontrada, boolean guardada, int agentesWolkvox,
                                    int agentesPlanta, List<String> avisos, EstadoSkills estado) {
    }

    public record ResultadoMapeo(int agentesConsultados, int agentesConSkills, int skillsEncontradas,
                                 List<String> errores, EstadoSkills estado) {
    }

    // =====================================================================
    // Consultas
    // =====================================================================

    public EstadoSkills estado(long operacionId) {
        PlantaActiva p = planta.cargar(operacionId);
        return QuarkusTransaction.requiringNew().call(() -> estado(operacionId, p));
    }

    private EstadoSkills estado(long operacionId, PlantaActiva p) {
        operacion(operacionId);
        Map<String, Set<String>> planta = agentesPorSkill(p.asignaciones());
        Map<String, Set<String>> wolkvox = new HashMap<>();
        Map<String, String> nombres = new TreeMap<>();
        for (SkillAgente s : SkillAgente.deOperacion(operacionId)) {
            wolkvox.computeIfAbsent(s.skillNormalizada, k -> new HashSet<>()).add(s.idAgente);
            nombres.putIfAbsent(s.skillNormalizada, s.skill);
        }
        p.asignaciones().forEach(a -> a.skills().forEach(s -> nombres.putIfAbsent(Textos.normalizar(s), s)));

        Map<String, SkillOperacion> registradas = new LinkedHashMap<>();
        SkillOperacion.deOperacion(operacionId).forEach(s -> registradas.put(s.nombreNormalizado, s));
        registradas.forEach((n, s) -> nombres.put(n, s.nombre));

        List<SkillVista> vistas = new ArrayList<>();
        nombres.forEach((normalizada, nombre) -> {
            SkillOperacion r = registradas.get(normalizada);
            vistas.add(new SkillVista(nombre, r != null && r.seleccionada, r != null,
                    planta.getOrDefault(normalizada, Set.of()).size(),
                    wolkvox.getOrDefault(normalizada, Set.of()).size(),
                    r == null ? null : r.registradaEn, r == null ? null : r.registradaPor));
        });
        vistas.sort((a, b) -> a.seleccionada() != b.seleccionada() ? (a.seleccionada() ? -1 : 1)
                : Textos.normalizar(a.nombre()).compareTo(Textos.normalizar(b.nombre())));

        List<String> seleccionadas = SkillOperacion.seleccionadas(operacionId);
        Set<String> conSkills = new HashSet<>();
        p.asignaciones().stream().filter(a -> !a.skills().isEmpty()).forEach(a -> conSkills.add(a.idAgente()));
        wolkvox.values().forEach(conSkills::addAll);

        List<String> avisos = new ArrayList<>(p.advertencias());
        if (seleccionadas.isEmpty()) {
            avisos.add("No hay skills seleccionadas: las alertas incluyen a todos los agentes. Selecciona una o "
                    + "varias skills para reportar solo esas.");
        }
        if (!cliente.consultaPorAgenteDisponible() && !cliente.consultaPorSkillDisponible()) {
            avisos.add("La consulta de skills en Wolkvox no está configurada (alertas.wolkvox.url-skills-*): "
                    + "las skills se toman de la columna de skills de la planta activa y del campo '"
                    + config.wolkvox().campoSkillsTiempoReal() + "' del tiempo real.");
        }
        return new EstadoSkills(vistas, seleccionadas, cliente.consultaPorAgenteDisponible(),
                cliente.consultaPorSkillDisponible(), config.wolkvox().campoSkillsTiempoReal(),
                p.tamano(), conSkills.size(), avisos);
    }

    /** Lo que necesita un reporte para filtrar y marcar las alertas por skill. */
    public SkillsAgentes paraReporte(long operacionId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Map<String, List<String>> porAgente = new HashMap<>();
            for (SkillAgente s : SkillAgente.deOperacion(operacionId)) {
                porAgente.computeIfAbsent(s.idAgente.trim(), k -> new ArrayList<>()).add(s.skill);
            }
            return new SkillsAgentes(porAgente, SkillOperacion.seleccionadas(operacionId),
                    config.wolkvox().campoSkillsTiempoReal(), config.wolkvox().camposNombreSkill());
        });
    }

    // =====================================================================
    // Cambios
    // =====================================================================

    /**
     * Busca una skill escrita a mano: en la planta activa y, si está configurado, en Wolkvox. Si
     * se encuentra (o si {@code forzar}), queda guardada y seleccionada como filtro.
     */
    public ResultadoBusqueda buscar(long operacionId, String escrita, boolean forzar) throws InterruptedException {
        String skill = validarNombre(escrita);
        String normalizada = Textos.normalizar(skill);
        Operacion op = QuarkusTransaction.requiringNew().call(() -> operacion(operacionId));
        PlantaActiva p = planta.cargar(operacionId);
        List<String> avisos = new ArrayList<>();

        int enPlanta = agentesPorSkill(p.asignaciones()).getOrDefault(normalizada, Set.of()).size();
        List<String> deWolkvox = List.of();
        if (cliente.consultaPorSkillDisponible()) {
            try {
                deWolkvox = cliente.agentesDeSkill(op.servidorWolkvox, cifrado.descifrar(op.tokenCifrado), skill)
                        .orElse(List.of());
                if (deWolkvox.isEmpty()) {
                    avisos.add("Wolkvox no devolvió agentes con la skill '" + skill + "'.");
                }
            } catch (FuenteDatosException | ValidacionException | IllegalStateException e) {
                avisos.add("No se pudo consultar Wolkvox: " + e.getMessage());
            }
        } else {
            avisos.add("La búsqueda de skills en Wolkvox no está configurada; solo se buscó en la planta activa.");
        }
        boolean encontrada = enPlanta > 0 || !deWolkvox.isEmpty();
        boolean guardar = encontrada || forzar;
        List<String> agentes = deWolkvox;
        String usuario = auditoria.usuario();
        QuarkusTransaction.requiringNew().run(() -> {
            if (!agentes.isEmpty()) {
                guardarAgentes(operacionId, skill, agentes, SkillAgente.Origen.BUSQUEDA);
            }
            if (guardar) {
                SkillOperacion s = registrar(operacionId, skill, usuario);
                s.seleccionada = true;
                s.agentes = Math.max(enPlanta, agentes.size());
                Operacion.<Operacion>findById(operacionId).perfilActivo = null;
            }
        });
        if (!guardar) {
            avisos.add(0, "No se encontró ningún agente con la skill '" + skill + "'. Revisa cómo está escrita; "
                    + "si de todas formas quieres usarla como filtro, guárdala igual.");
        } else {
            auditoria.registrar("buscar-skill", "operacion=" + operacionId + " skill=" + skill + " planta=" + enPlanta
                    + " wolkvox=" + agentes.size() + (encontrada ? "" : " (guardada sin agentes)"));
        }
        return new ResultadoBusqueda(skill, encontrada, guardar, agentes.size(), enPlanta, avisos, estado(operacionId));
    }

    /** Consulta en Wolkvox las skills de cada agente de la planta activa y las guarda. */
    public ResultadoMapeo mapear(long operacionId) throws InterruptedException {
        if (!cliente.consultaPorAgenteDisponible()) {
            throw new ValidacionException("La consulta de skills por agente no está configurada "
                    + "(alertas.wolkvox.url-skills-agente). Escribe las skills a mano o agrégalas a la planta activa.");
        }
        Operacion op = QuarkusTransaction.requiringNew().call(() -> operacion(operacionId));
        PlantaActiva p = planta.cargar(operacionId);
        if (p.tamano() == 0) {
            throw new ValidacionException("La operación no tiene planta activa: primero carga los agentes.");
        }
        String token;
        try {
            token = cifrado.descifrar(op.tokenCifrado);
        } catch (IllegalStateException e) {
            throw new ValidacionException(e.getMessage());
        }
        auditoria.registrar("mapear-skills", "operacion=" + operacionId + " (" + op.nombre + ") agentes=" + p.tamano());

        Map<String, List<String>> encontrados = new LinkedHashMap<>();
        List<String> errores = new ArrayList<>();
        int consultados = 0;
        for (Asignacion a : p.asignaciones()) {
            if (consultados >= MAX_AGENTES_MAPEO) {
                errores.add("Se consultaron solo los primeros " + MAX_AGENTES_MAPEO + " agentes.");
                break;
            }
            consultados++;
            try {
                List<String> skills = cliente.skillsDeAgente(op.servidorWolkvox, token, a.idAgente()).orElse(List.of());
                if (!skills.isEmpty()) {
                    encontrados.put(a.idAgente(), skills);
                }
            } catch (FuenteDatosException | ValidacionException e) {
                errores.add("Agente " + a.idAgente() + ": " + e.getMessage());
                if (errores.size() >= 5 && encontrados.isEmpty()) {
                    errores.add("Se detuvo la consulta: Wolkvox está fallando con todos los agentes.");
                    break;
                }
            }
            Thread.sleep(Math.max(0, config.wolkvox().pausaSkillsMs()));
        }

        Set<String> skills = new HashSet<>();
        encontrados.values().forEach(l -> l.forEach(s -> skills.add(Textos.normalizar(s))));
        QuarkusTransaction.requiringNew().run(() -> {
            SkillAgente.delete("operacionId = ?1 and origen = ?2", operacionId, SkillAgente.Origen.API_AGENTE);
            SkillAgente.flush();
            encontrados.forEach((agente, lista) -> lista.forEach(s ->
                    guardarAgente(operacionId, agente, s, SkillAgente.Origen.API_AGENTE)));
        });
        LOG.infof("[%s] Skills mapeadas: %d agentes consultados, %d con skills, %d skills distintas, %d errores",
                op.nombre, consultados, encontrados.size(), skills.size(), errores.size());
        return new ResultadoMapeo(consultados, encontrados.size(), skills.size(),
                errores.stream().limit(20).toList(), estado(operacionId));
    }

    /** Deja seleccionadas exactamente estas skills (las demás quedan guardadas pero sin seleccionar). */
    public EstadoSkills seleccionar(long operacionId, Collection<String> nombres) {
        String usuario = auditoria.usuario();
        QuarkusTransaction.requiringNew().run(() -> {
            aplicarSeleccion(operacionId, nombres, usuario);
            Operacion.<Operacion>findById(operacionId).perfilActivo = null;
        });
        auditoria.registrar("seleccionar-skills", "operacion=" + operacionId + " skills=" + nombres);
        return estado(operacionId);
    }

    /** Usado también por los perfiles: no toca el perfil activo. Debe llamarse dentro de una transacción. */
    public void aplicarSeleccion(long operacionId, Collection<String> nombres, String usuario) {
        operacion(operacionId);
        List<String> lista = Textos.separarLista(String.join(",", nombres == null ? List.of() : nombres));
        if (lista.size() > MAX_SELECCIONADAS) {
            throw new ValidacionException("Se pueden seleccionar hasta " + MAX_SELECCIONADAS + " skills.");
        }
        Set<String> elegidas = new HashSet<>();
        for (String nombre : lista) {
            String valido = validarNombre(nombre);
            elegidas.add(Textos.normalizar(valido));
            registrar(operacionId, valido, usuario).seleccionada = true;
        }
        for (SkillOperacion s : SkillOperacion.deOperacion(operacionId)) {
            if (!elegidas.contains(s.nombreNormalizado)) {
                s.seleccionada = false;
            }
        }
    }

    /** Quita una skill de la operación (y las búsquedas guardadas de esa skill). */
    public EstadoSkills quitar(long operacionId, String nombre) {
        String normalizada = Textos.normalizar(nombre);
        QuarkusTransaction.requiringNew().run(() -> {
            operacion(operacionId);
            SkillOperacion.delete("operacionId = ?1 and nombreNormalizado = ?2", operacionId, normalizada);
            SkillAgente.delete("operacionId = ?1 and skillNormalizada = ?2 and origen = ?3", operacionId, normalizada,
                    SkillAgente.Origen.BUSQUEDA);
        });
        auditoria.registrar("quitar-skill", "operacion=" + operacionId + " skill=" + nombre);
        return estado(operacionId);
    }

    // =====================================================================
    // Internos
    // =====================================================================

    private SkillOperacion registrar(long operacionId, String nombre, String usuario) {
        String normalizada = Textos.normalizar(nombre);
        SkillOperacion s = SkillOperacion.buscar(operacionId, normalizada);
        if (s == null) {
            s = new SkillOperacion();
            s.operacionId = operacionId;
            s.nombre = nombre;
            s.nombreNormalizado = normalizada;
            s.registradaEn = LocalDateTime.now(reloj);
            s.registradaPor = usuario;
            s.persist();
        }
        return s;
    }

    private void guardarAgentes(long operacionId, String skill, List<String> agentes, SkillAgente.Origen origen) {
        for (String agente : agentes) {
            guardarAgente(operacionId, agente, skill, origen);
        }
    }

    private void guardarAgente(long operacionId, String agente, String skill, SkillAgente.Origen origen) {
        String id = recortar(agente.trim(), 50);
        String normalizada = recortar(Textos.normalizar(skill), 200);
        SkillAgente existente = SkillAgente.find("operacionId = ?1 and idAgente = ?2 and skillNormalizada = ?3",
                operacionId, id, normalizada).firstResult();
        SkillAgente s = existente == null ? new SkillAgente() : existente;
        s.operacionId = operacionId;
        s.idAgente = id;
        s.skill = recortar(skill.trim(), 200);
        s.skillNormalizada = normalizada;
        s.origen = origen;
        s.actualizado = LocalDateTime.now(reloj);
        if (existente == null) {
            s.persist();
        }
    }

    private static Map<String, Set<String>> agentesPorSkill(Collection<Asignacion> asignaciones) {
        Map<String, Set<String>> mapa = new HashMap<>();
        for (Asignacion a : asignaciones) {
            for (String s : a.skills()) {
                mapa.computeIfAbsent(Textos.normalizar(s), k -> new HashSet<>()).add(a.idAgente());
            }
        }
        return mapa;
    }

    static String validarNombre(String nombre) {
        String s = Optional.ofNullable(nombre).map(String::trim).orElse("").replaceAll("\\s+", " ");
        if (s.isEmpty()) {
            throw new ValidacionException("Escribe el nombre de la skill.");
        }
        if (s.length() > 200 || !s.matches("[\\p{L}\\p{N} ._/()&+#-]+")) {
            throw new ValidacionException("El nombre de la skill solo puede tener letras, números, espacios y . _ - / ( ) & + # "
                    + "(máximo 200 caracteres).");
        }
        return s;
    }

    private static String recortar(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static Operacion operacion(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + id + ".");
        }
        return op;
    }
}
