package com.covinoc.wolkvox.desconexiones;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.excepciones.ExcepcionesActivas;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones;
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
import java.util.Set;
import java.util.stream.Collectors;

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
    ClienteSesionesWolkvox sesiones;

    @Inject
    ServicioExcepciones excepciones;

    @Inject
    Auditoria auditoria;

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    /**
     * Revisa las desconexiones dentro de un reporte. Usa el mismo tiempo real que las alertas, así
     * todo corresponde al mismo momento. Por cada agente de la planta del día que no está conectado:
     * <ul>
     *   <li>con excepción "no avisar desconexiones" de hoy: no se notifica;</li>
     *   <li>menos de la tolerancia (3 min): no se notifica (reinicios o fallos cortos);</li>
     *   <li>menos del umbral (30 min): se notifica en este reporte;</li>
     *   <li>al llegar al umbral: pasa a revisión (campana) y deja de notificarse mientras se revisa;</li>
     *   <li>si el analista aprueba la excepción: no se notifica más en el día;</li>
     *   <li>si la deniega: se notifica en cada reporte mientras siga desconectado.</li>
     * </ul>
     * Si se reconecta y vuelve a desconectarse, es un caso nuevo (otra hora de salida).
     */
    public Revision revisar(long operacionId, String servidor, String token, List<Agente> conectados, PlantaActiva cap,
                            ExcepcionesActivas activas) throws FuenteDatosException, InterruptedException {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        List<SesionDia> plantaDelDia = sesiones.delDia(servidor, token, ahora.toLocalDate(), ahora);
        Set<String> ids = conectados.stream().map(a -> a.id().trim()).collect(Collectors.toSet());
        List<DetectorDesconexiones.Desconectado> desconectados = DetectorDesconexiones.detectar(plantaDelDia, ids, ahora);
        Map<String, Estado> casos = QuarkusTransaction.requiringNew().call(() -> {
            Map<String, Estado> m = new HashMap<>();
            Desconexion.delDia(operacionId, ahora.toLocalDate()).forEach(d -> m.put(caso(d.agenteId, d.desde), d.estado));
            return m;
        });
        int umbral = config.wolkvox().minutosDesconexion();
        int tolerancia = config.wolkvox().minutosToleranciaDesconexion();
        int enTolerancia = 0;
        int exceptuados = 0;
        int nuevos = 0;
        int enRevision = 0;
        List<Infraccion> notificar = new ArrayList<>();
        for (DetectorDesconexiones.Desconectado d : desconectados) {
            SesionDia s = d.sesion();
            if (d.minutos() < tolerancia) {
                enTolerancia++; // margen de error: un reinicio o fallo corto no se notifica
                continue;
            }
            if (activas.excluidoDeDesconexiones(s.agenteId())) {
                exceptuados++;
                continue;
            }
            long segundos = Math.max(0, Duration.between(s.logout(), ahora).toSeconds());
            Agente agente = new Agente(s.agenteId(), s.nombre(), "Desconectado", segundos, null);
            Asignacion asignacion = cap.buscar(agente).orElse(null);
            Estado estado = casos.get(caso(s.agenteId(), s.logout()));
            if (estado == null && d.minutos() >= umbral) {
                String coordinador = asignacion == null ? null
                        : Textos.vacio(asignacion.coordinador().nombreVisible()) ? null : asignacion.coordinador().nombreVisible();
                if (crearSiNoExiste(operacionId, s, coordinador, ahora, d.minutos())) {
                    nuevos++;
                }
                estado = Estado.PENDIENTE;
            }
            if (estado == Estado.PENDIENTE || estado == Estado.APROBADA) {
                enRevision += estado == Estado.PENDIENTE ? 1 : 0;
                continue;
            }
            // Menos del umbral, o excepción denegada: se notifica en este reporte
            notificar.add(new Infraccion(agente, TipoRegla.DESCONEXION, HORA.format(s.logout()), segundos,
                    umbral * 60L, asignacion));
        }
        LOG.infof("Desconexiones: planta del día %d, conectados %d, desconectados %d, menos de %d min %d, a notificar %d, en revisión %d (nuevos %d), con excepción %d",
                plantaDelDia.size(), ids.size(), desconectados.size(), tolerancia, enTolerancia, notificar.size(), enRevision, nuevos, exceptuados);
        return new Revision(desconectados.size(), nuevos, exceptuados, enRevision, notificar);
    }

    private static String caso(String agenteId, LocalDateTime desde) {
        return agenteId.trim() + "|" + desde;
    }

    private boolean crearSiNoExiste(long operacionId, SesionDia s, String coordinador, LocalDateTime ahora, long minutos) {
        return QuarkusTransaction.requiringNew().call(() -> {
            if (Desconexion.count("operacionId = ?1 and agenteId = ?2 and desde = ?3", operacionId, s.agenteId(), s.logout()) > 0) {
                return false; // ya hay aviso de esta desconexión: no se repite
            }
            Desconexion d = new Desconexion();
            d.operacionId = operacionId;
            d.fecha = ahora.toLocalDate();
            d.agenteId = s.agenteId();
            d.agenteNombre = Textos.recortar(s.nombre(), 300);
            d.coordinador = Textos.recortar(coordinador, 300);
            d.desde = s.logout();
            d.detectadaEn = ahora;
            d.minutosDetectada = (int) Math.min(Integer.MAX_VALUE, minutos);
            d.estado = Estado.PENDIENTE;
            d.persist();
            auditoria.registrar("aviso-desconexion", "operacion=" + operacionId + " agente=" + s.agenteId()
                    + " desde=" + s.logout() + " minutos=" + minutos);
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
