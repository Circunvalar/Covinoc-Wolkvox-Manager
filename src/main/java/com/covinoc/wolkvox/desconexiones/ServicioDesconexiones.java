package com.covinoc.wolkvox.desconexiones;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.excepciones.ExcepcionesActivas;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones;
import com.covinoc.wolkvox.persistencia.AgenteDia;
import com.covinoc.wolkvox.persistencia.Desconexion;
import com.covinoc.wolkvox.persistencia.Desconexion.Estado;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Desconexiones largas (RF-ALE-24 a RF-ALE-26, RF-ALE-30). En cada reporte se arma la planta del
 * día con el reporte Login - Logout; quien no esté en el tiempo real está desconectado desde su
 * logout. Pasado el umbral se crea un aviso (una sola vez por desconexión) y nada va a Teams hasta
 * que un analista decide: aprobar una excepción o reportar.
 */
@ApplicationScoped
public class ServicioDesconexiones {

    private static final Logger LOG = Logger.getLogger(ServicioDesconexiones.class);
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    /** Desconexión como la ve la página. */
    public record VistaDesconexion(long id, long operacionId, String operacion, String agenteId, String agenteNombre,
                                   String coordinador, LocalDateTime desde, long minutos, Estado estado,
                                   String decididaPor, LocalDateTime decididaEn, String motivo) {
    }

    /** Lo que dejó la revisión de desconexiones en un reporte. */
    public record Revision(int desconectados, int nuevosAvisos, int exceptuados, int enRevision, List<Infraccion> notificar) {
    }

    @Inject
    ServicioExcepciones excepciones;

    @Inject
    Auditoria auditoria;

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    /**
     * Revisa las desconexiones dentro de un reporte, solo con el tiempo real de los reportes (el reporte
     * Login - Logout de Wolkvox llega con retraso). Quien se vio conectado hoy y no aparece en este
     * tiempo real está desconectado desde el último reporte en que apareció:
     * <ul>
     *   <li>con excepción "no avisar desconexiones" de hoy: no se notifica;</li>
     *   <li>1 o 2 reportes seguidos sin aparecer: se notifica en el reporte;</li>
     *   <li>3 reportes seguidos (sin importar el tiempo entre ellos): pasa a revisión (campana) y deja de
     *       notificarse mientras se revisa;</li>
     *   <li>si el analista aprueba la excepción: no se notifica más en el día;</li>
     *   <li>si la deniega: se notifica en cada reporte mientras siga desconectado.</li>
     * </ul>
     * Si vuelve a aparecer, sus ausencias vuelven a cero; si se va otra vez, es un caso nuevo.
     */
    public Revision revisar(long operacionId, List<Agente> conectados, PlantaActiva cap, ExcepcionesActivas activas) {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        LocalDate hoy = ahora.toLocalDate();
        record Previo(Map<String, DetectorDesconexiones.Visto> vistos, Map<String, Estado> casos) {
        }
        Previo previo = QuarkusTransaction.requiringNew().call(() -> {
            Map<String, DetectorDesconexiones.Visto> vistos = new HashMap<>();
            AgenteDia.delDia(operacionId, hoy).forEach(v -> vistos.put(v.agenteId,
                    new DetectorDesconexiones.Visto(v.agenteId, v.agenteNombre, v.primeraVez, v.ultimaVez, v.ausencias)));
            Map<String, Estado> casos = new HashMap<>();
            Desconexion.delDia(operacionId, hoy).forEach(d -> casos.put(caso(d.agenteId, d.desde), d.estado));
            return new Previo(vistos, casos);
        });
        DetectorDesconexiones.Resultado r = DetectorDesconexiones.registrar(previo.vistos(), conectados, ahora);
        guardarVistos(operacionId, hoy, r.vistos());

        int umbral = config.wolkvox().reportesDesconexion();
        int exceptuados = 0;
        int nuevos = 0;
        int enRevision = 0;
        List<Infraccion> notificar = new ArrayList<>();
        for (DetectorDesconexiones.Visto v : r.desconectados()) {
            if (activas.excluidoDeDesconexiones(v.agenteId())) {
                exceptuados++;
                continue;
            }
            long segundos = Math.max(0, Duration.between(v.ultimaVez(), ahora).toSeconds());
            Agente agente = new Agente(v.agenteId(), v.nombre(), "Desconectado", segundos, null);
            Asignacion asignacion = cap.buscar(agente).orElse(null);
            Estado estado = previo.casos().get(caso(v.agenteId(), v.ultimaVez()));
            if (estado == null && v.ausencias() >= umbral) {
                String coordinador = asignacion == null || Textos.vacio(asignacion.coordinador().nombreVisible())
                        ? null : asignacion.coordinador().nombreVisible();
                if (crearSiNoExiste(operacionId, v, agente.nombreVisible(), coordinador, ahora, segundos / 60)) {
                    nuevos++;
                }
                estado = Estado.PENDIENTE;
            }
            if (estado == Estado.PENDIENTE || estado == Estado.APROBADA) {
                enRevision += estado == Estado.PENDIENTE ? 1 : 0;
                continue;
            }
            // Menos de 3 reportes seguidos, o excepción denegada: se notifica en este reporte
            notificar.add(new Infraccion(agente, TipoRegla.DESCONEXION, HORA.format(v.ultimaVez()), segundos, 0, asignacion));
        }
        LOG.infof("Desconexiones: vistos hoy %d, conectados ahora %d, desconectados %d, a notificar %d, en revisión %d (nuevos %d), con excepción %d",
                r.vistos().size(), r.vistos().size() - r.desconectados().size(), r.desconectados().size(), notificar.size(),
                enRevision, nuevos, exceptuados);
        return new Revision(r.desconectados().size(), nuevos, exceptuados, enRevision, notificar);
    }

    private void guardarVistos(long operacionId, LocalDate hoy, List<DetectorDesconexiones.Visto> vistos) {
        QuarkusTransaction.requiringNew().run(() -> {
            Map<String, AgenteDia> guardados = new HashMap<>();
            AgenteDia.delDia(operacionId, hoy).forEach(a -> guardados.put(a.agenteId, a));
            for (DetectorDesconexiones.Visto v : vistos) {
                AgenteDia a = guardados.get(v.agenteId());
                if (a == null) {
                    a = new AgenteDia();
                    a.operacionId = operacionId;
                    a.fecha = hoy;
                    a.agenteId = Textos.recortar(v.agenteId(), 50);
                    a.primeraVez = v.primeraVez();
                }
                a.agenteNombre = Textos.recortar(v.nombre(), 300);
                a.ultimaVez = v.ultimaVez();
                a.ausencias = v.ausencias();
                if (a.id == null) {
                    a.persist();
                }
            }
        });
    }

    /** Agentes vistos hoy en los reportes de la operación (para elegir en una excepción). */
    public List<Agente> vistosHoy(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> AgenteDia.delDia(operacionId, LocalDate.now(reloj)).stream()
                .map(a -> new Agente(a.agenteId, a.agenteNombre, "", 0, null)).toList());
    }

    private static String caso(String agenteId, LocalDateTime desde) {
        return agenteId.trim() + "|" + desde;
    }

    private boolean crearSiNoExiste(long operacionId, DetectorDesconexiones.Visto v, String nombre, String coordinador,
                                    LocalDateTime ahora, long minutos) {
        return QuarkusTransaction.requiringNew().call(() -> {
            if (Desconexion.count("operacionId = ?1 and agenteId = ?2 and desde = ?3", operacionId, v.agenteId(), v.ultimaVez()) > 0) {
                return false; // ya hay aviso de esta desconexión: no se repite
            }
            Desconexion d = new Desconexion();
            d.operacionId = operacionId;
            d.fecha = ahora.toLocalDate();
            d.agenteId = v.agenteId();
            d.agenteNombre = Textos.recortar(nombre, 300);
            d.coordinador = Textos.recortar(coordinador, 300);
            d.desde = v.ultimaVez();
            d.detectadaEn = ahora;
            d.minutosDetectada = (int) Math.min(Integer.MAX_VALUE, minutos);
            d.estado = Estado.PENDIENTE;
            d.persist();
            auditoria.registrar("aviso-desconexion", "operacion=" + operacionId + " agente=" + v.agenteId()
                    + " desde=" + v.ultimaVez() + " reportes=" + v.ausencias());
            return true;
        });
    }

    /** Los avisos pendientes de hoy en todas las operaciones (la campana). */
    public List<VistaDesconexion> pendientesHoy() {
        return QuarkusTransaction.joiningExisting().call(() -> {
            LocalDate hoy = LocalDate.now(reloj);
            Map<Long, String> nombres = new HashMap<>();
            return Desconexion.pendientes().stream().filter(d -> d.fecha.equals(hoy))
                    .map(d -> vista(d, nombres.computeIfAbsent(d.operacionId, ServicioDesconexiones::nombreOperacion)))
                    .toList();
        });
    }

    public List<VistaDesconexion> deHoy(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            String nombre = nombreOperacion(operacionId);
            if (nombre == null) {
                throw new NoEncontradoException("La operación ya no existe.");
            }
            return Desconexion.delDia(operacionId, LocalDate.now(reloj)).stream().map(d -> vista(d, nombre)).toList();
        });
    }

    /** Aprobar excepción: no se reporta y se crea la excepción "excluir de desconexiones" de hoy. */
    public VistaDesconexion aprobar(long operacionId, long desconexionId, String motivo) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            Desconexion d = pendiente(operacionId, desconexionId);
            String texto = motivo == null ? "" : motivo.trim();
            if (texto.isEmpty()) {
                throw new ValidacionException("Escribe el motivo de la excepción.");
            }
            excepciones.desdeDesconexion(operacionId, d.agenteId, d.agenteNombre, texto, d.id);
            d.estado = Estado.APROBADA;
            d.decididaPor = auditoria.usuario();
            d.decididaEn = LocalDateTime.now(reloj);
            d.motivo = Textos.recortar(texto, 1000);
            auditoria.registrar("aprobar-desconexion", "operacion=" + operacionId + " desconexion=" + d.id + " agente=" + d.agenteId);
            return vista(d, nombreOperacion(operacionId));
        });
    }

    /**
     * Denegar la excepción: no se envía nada en este momento; desde el siguiente reporte el agente vuelve
     * a notificarse en cada reporte mientras siga desconectado (esta misma desconexión).
     */
    public VistaDesconexion denegar(long operacionId, long desconexionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            Desconexion d = pendiente(operacionId, desconexionId);
            d.estado = Estado.DENEGADA;
            d.decididaPor = auditoria.usuario();
            d.decididaEn = LocalDateTime.now(reloj);
            auditoria.registrar("denegar-desconexion", "operacion=" + operacionId + " desconexion=" + d.id + " agente=" + d.agenteId);
            return vista(d, nombreOperacion(operacionId));
        });
    }

    private Desconexion pendiente(long operacionId, long desconexionId) {
        Desconexion d = Desconexion.findById(desconexionId);
        if (d == null || !d.operacionId.equals(operacionId)) {
            throw new NoEncontradoException("Esa desconexión no es de esta operación.");
        }
        if (d.estado != Estado.PENDIENTE) {
            throw new ValidacionException("Esa desconexión ya se revisó (" + (d.estado == Estado.APROBADA ? "se aprobó una excepción"
                    : "se denegó la excepción") + " por " + d.decididaPor + ").");
        }
        return d;
    }

    private static String nombreOperacion(long operacionId) {
        Operacion op = Operacion.findById(operacionId);
        return op == null ? null : op.nombre;
    }

    private VistaDesconexion vista(Desconexion d, String operacion) {
        // Mientras está pendiente se muestra cuánto lleva; ya decidida, cuánto llevaba al decidir
        LocalDateTime hasta = d.estado == Estado.PENDIENTE || d.decididaEn == null ? LocalDateTime.now(reloj) : d.decididaEn;
        long minutos = Math.max(d.minutosDetectada, Duration.between(d.desde, hasta).toMinutes());
        return new VistaDesconexion(d.id, d.operacionId, operacion, d.agenteId, d.agenteNombre, d.coordinador, d.desde, minutos,
                d.estado, d.decididaPor, d.decididaEn, d.motivo);
    }
}
