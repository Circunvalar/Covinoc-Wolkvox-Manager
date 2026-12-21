package com.covinoc.wolkvox.desconexiones;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.error.AlertasException;
import com.covinoc.wolkvox.error.EnCursoException;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.excepciones.ExcepcionesActivas;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones;
import com.covinoc.wolkvox.notificacion.FabricaNotificadores;
import com.covinoc.wolkvox.notificacion.ResumenAlertas;
import com.covinoc.wolkvox.persistencia.Desconexion;
import com.covinoc.wolkvox.persistencia.Desconexion.Estado;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.planta.ServicioPlanta;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta;
import com.covinoc.wolkvox.tarjeta.ServicioTarjeta;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
    public record Revision(int desconectados, int nuevosAvisos, int exceptuados) {
    }

    @Inject
    ClienteSesionesWolkvox sesiones;

    @Inject
    ServicioExcepciones excepciones;

    @Inject
    ServicioPlanta planta;

    @Inject
    ServicioTarjeta tarjetas;

    @Inject
    FabricaNotificadores notificadores;

    @Inject
    CifradoSecretos cifrado;

    @Inject
    Auditoria auditoria;

    @Inject
    ConfigAlertas config;

    @Inject
    Clock reloj;

    private final Set<Long> reportando = ConcurrentHashMap.newKeySet();

    /**
     * Revisa las desconexiones dentro de un reporte. Usa el mismo tiempo real que las alertas, así
     * todo corresponde al mismo momento.
     */
    public Revision revisar(long operacionId, String servidor, String token, List<Agente> conectados, PlantaActiva cap,
                            ExcepcionesActivas activas) throws FuenteDatosException, InterruptedException {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        List<SesionDia> plantaDelDia = sesiones.delDia(servidor, token, ahora.toLocalDate(), ahora);
        Set<String> ids = conectados.stream().map(a -> a.id().trim()).collect(Collectors.toSet());
        List<DetectorDesconexiones.Desconectado> desconectados = DetectorDesconexiones.detectar(plantaDelDia, ids, ahora);
        int umbral = config.wolkvox().minutosDesconexion();
        int exceptuados = 0;
        int nuevos = 0;
        for (DetectorDesconexiones.Desconectado d : desconectados) {
            if (d.minutos() < umbral) {
                continue;
            }
            SesionDia s = d.sesion();
            if (activas.excluidoDeDesconexiones(s.agenteId())) {
                exceptuados++;
                continue;
            }
            String coordinador = cap.buscar(new Agente(s.agenteId(), s.nombre(), "", -1, null))
                    .map(Asignacion::coordinador).map(c -> c.nombreVisible()).filter(c -> !c.isBlank()).orElse(null);
            if (crearSiNoExiste(operacionId, s, coordinador, ahora, d.minutos())) {
                nuevos++;
            }
        }
        LOG.infof("Desconexiones: planta del día %d, conectados %d, desconectados %d, avisos nuevos %d, con excepción %d",
                plantaDelDia.size(), ids.size(), desconectados.size(), nuevos, exceptuados);
        return new Revision(desconectados.size(), nuevos, exceptuados);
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

    /** Reportar: se envía a Teams mencionando al coordinador del agente. */
    public VistaDesconexion reportar(long operacionId, long desconexionId) throws AlertasException, InterruptedException {
        if (!reportando.add(desconexionId)) {
            throw new EnCursoException("Esa desconexión ya se está reportando.");
        }
        try {
            record Datos(Desconexion d, String operacion, boolean enviar, String webhook, PlantillaTarjeta plantilla) {
            }
            Datos datos = QuarkusTransaction.requiringNew().call(() -> {
                Desconexion d = pendiente(operacionId, desconexionId);
                Operacion op = Operacion.findById(operacionId);
                return new Datos(d, op.nombre, op.enviarTeams, op.webhookCifrado, tarjetas.desdeJson(op.plantillaTarjeta));
            });
            if (!datos.enviar()) {
                throw new ValidacionException("El envío a Teams está desactivado en esta operación. Actívalo en \"Envío y horario\".");
            }
            if (datos.webhook() == null) {
                throw new ValidacionException("La operación no tiene enlace de Teams. Agrégalo en \"Envío y horario\".");
            }
            Desconexion d = datos.d();
            LocalDateTime ahora = LocalDateTime.now(reloj);
            long segundos = Math.max(0, Duration.between(d.desde, ahora).toSeconds());
            Agente agente = new Agente(d.agenteId, d.agenteNombre, "Desconectado", segundos, null);
            Asignacion asignacion = planta.cargar(operacionId).buscar(agente).orElse(null);
            Infraccion infraccion = new Infraccion(agente, TipoRegla.DESCONEXION, "Desconexión desde las " + HORA.format(d.desde),
                    segundos, config.wolkvox().minutosDesconexion() * 60L, asignacion);
            notificadores.teams(cifrado.descifrar(datos.webhook()), datos.plantilla())
                    .notificar(new ResumenAlertas(datos.operacion(), ahora, OrigenReporte.MANUAL, List.of(infraccion), null));
            return QuarkusTransaction.requiringNew().call(() -> {
                Desconexion guardada = pendiente(operacionId, desconexionId);
                guardada.estado = Estado.REPORTADA;
                guardada.decididaPor = auditoria.usuario();
                guardada.decididaEn = LocalDateTime.now(reloj);
                auditoria.registrar("reportar-desconexion", "operacion=" + operacionId + " desconexion=" + guardada.id
                        + " agente=" + guardada.agenteId + " coordinador=" + (asignacion == null ? "-" : asignacion.coordinador().nombreVisible()));
                return vista(guardada, datos.operacion());
            });
        } finally {
            reportando.remove(desconexionId);
        }
    }

    private Desconexion pendiente(long operacionId, long desconexionId) {
        Desconexion d = Desconexion.findById(desconexionId);
        if (d == null || !d.operacionId.equals(operacionId)) {
            throw new NoEncontradoException("Esa desconexión no es de esta operación.");
        }
        if (d.estado != Estado.PENDIENTE) {
            throw new ValidacionException("Esa desconexión ya se revisó (" + (d.estado == Estado.APROBADA ? "se aprobó una excepción"
                    : "se reportó") + " por " + d.decididaPor + ").");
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
