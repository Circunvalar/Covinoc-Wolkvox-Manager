package com.covinoc.wolkvox.reporte;

import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.planta.ServicioPlanta;
import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.AlertaRegistrada;
import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.dominio.ResultadoReporte;
import com.covinoc.wolkvox.dominio.ResultadoReporte.Estado;
import com.covinoc.wolkvox.desconexiones.ServicioDesconexiones;
import com.covinoc.wolkvox.error.AlertasException;
import com.covinoc.wolkvox.excepciones.ExcepcionesActivas;
import com.covinoc.wolkvox.excepciones.ServicioExcepciones;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.NotificacionException;
import com.covinoc.wolkvox.error.ReporteExcelException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.notificacion.FabricaNotificadores;
import com.covinoc.wolkvox.notificacion.Notificador;
import com.covinoc.wolkvox.notificacion.ResumenAlertas;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.persistencia.PerfilAlertas;
import com.covinoc.wolkvox.persistencia.Reporte;
import com.covinoc.wolkvox.reglas.EvaluadorReglas;
import com.covinoc.wolkvox.reglas.ReglasTiempo;
import com.covinoc.wolkvox.reglas.ServicioReglas;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.skills.FiltroSkills;
import com.covinoc.wolkvox.skills.ServicioSkills;
import com.covinoc.wolkvox.skills.SkillsAgentes;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta;
import com.covinoc.wolkvox.tarjeta.ServicioTarjeta;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;

/**
 * Hace un reporte completo de UNA operación: reglas → agentes de Wolkvox → cruce con el
 * planta activa → Excel → alerta a Teams → historial.
 * <p>
 * Ningún error se propaga: todo termina en un {@link ResultadoReporte} con el motivo. Solo corre
 * un reporte a la vez por operación.
 */
@ApplicationScoped
public class ServicioReporte {

    private static final Logger LOG = Logger.getLogger(ServicioReporte.class);
    /** Cuánto espera un reporte automático si hay uno manual en curso. */
    private static final long ESPERA_AUTOMATICO_SEG = 120;

    @Inject
    ConectorWolkvox wolkvox;

    @Inject
    ServicioReglas servicioReglas;

    @Inject
    ServicioPlanta servicioPlanta;

    @Inject
    ServicioSkills servicioSkills;

    @Inject
    ServicioAcumuladoDia acumulado;

    @Inject
    ServicioExcepciones servicioExcepciones;

    @Inject
    ServicioDesconexiones desconexiones;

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

    private final EvaluadorReglas evaluador = new EvaluadorReglas();
    private final Map<Long, ReentrantLock> enCurso = new ConcurrentHashMap<>();

    /** Todo lo que necesita un reporte, leído de la base de datos en un solo momento. */
    record Instantanea(long id, String nombre, String servidor, String tokenCifrado, String webhookCifrado,
                       boolean enviarTeams, boolean incluirTodos, Contacto coordinadorDefecto,
                       PlantillaTarjeta plantilla, ReglasTiempo reglas, PlantaActiva planta, SkillsAgentes skills,
                       String perfil, ExcepcionesActivas excepciones) {
    }

    /** Archivo para descargar. */
    public record ArchivoDescarga(String nombre, byte[] contenido) {
    }

    private record Salida(ResultadoReporte resultado, byte[] excel, Set<String> estadosVistos, boolean registroDia) {
    }

    public ResultadoReporte ejecutar(long operacionId, OrigenReporte origen) {
        LocalDateTime inicio = LocalDateTime.now(reloj);
        Instantanea op = instantanea(operacionId);
        String solicitadoPor = origen == OrigenReporte.MANUAL ? auditoria.usuario() : Auditoria.SISTEMA;
        if (origen == OrigenReporte.MANUAL) {
            auditoria.registrar("reporte-manual", "operacion=" + op.id() + " (" + op.nombre() + ")");
        }
        ReentrantLock candado = enCurso.computeIfAbsent(operacionId, id -> new ReentrantLock());
        boolean adquirido;
        try {
            adquirido = origen == OrigenReporte.MANUAL
                    ? candado.tryLock()
                    : candado.tryLock(ESPERA_AUTOMATICO_SEG, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return omitido(op, origen, solicitadoPor, inicio, "La aplicación se está cerrando.");
        }
        if (!adquirido) {
            return omitido(op, origen, solicitadoPor, inicio, "Ya hay un reporte de esta operación en curso; espera a que termine.");
        }
        MDC.put("operacion", "[" + op.nombre() + "] ");
        try {
            Salida salida = ejecutarBloqueado(op, origen, solicitadoPor, inicio);
            ResultadoReporte r = salida.resultado();
            LOG.infof("Reporte %s %s en %d ms | agentes=%d alertas=%d skills=%s perfil=%s notificado=%s problemas=%s error=%s",
                    origen, r.estado(), r.duracionMs(), r.agentes(), r.alertas(),
                    op.skills().seleccionadas().isEmpty() ? "(todas)" : op.skills().seleccionadas(),
                    op.perfil() == null ? "-" : op.perfil(), r.notificaciones(), r.problemas(), r.motivoError());
            ResultadoReporte guardado = guardar(r, salida.excel(), salida.estadosVistos());
            if (guardado.reporteId() != null && salida.registroDia()) {
                acumulado.vincular(op.id(), inicio, guardado.reporteId());
            }
            return guardado;
        } finally {
            MDC.remove("operacion");
            candado.unlock();
        }
    }

    private Salida ejecutarBloqueado(Instantanea op, OrigenReporte origen, String solicitadoPor, LocalDateTime inicio) {
        Instant t0 = reloj.instant();
        List<String> advertencias = new ArrayList<>();
        List<String> problemas = new ArrayList<>();
        Set<String> estadosVistos = null;
        try {
            if (op.reglas().vacias()) {
                advertencias.add("La operación no tiene reglas activas: no habrá alertas.");
            }

            // 1. Agentes (si esto falla, no hay reporte)
            String token = cifrado.descifrar(op.tokenCifrado());
            List<Agente> agentes = wolkvox.obtenerAgentes(op.servidor(), token);
            estadosVistos = agentes.stream().map(Agente::estado).filter(s -> !s.isBlank())
                    .collect(TreeSet::new, Set::add, Set::addAll);
            if (agentes.isEmpty()) {
                advertencias.add("Wolkvox no devolvió agentes conectados.");
            }

            // 2. Reglas + cruce con la planta activa
            PlantaActiva cap = op.planta();
            advertencias.addAll(cap.advertencias());
            if (cap.tamano() == 0) {
                advertencias.add("La operación no tiene planta activa: las alertas quedan en el registro, pero no se "
                        + "notifica a nadie en Teams.");
            }
            List<Infraccion> todas = evaluador.evaluar(agentes, op.reglas()).stream()
                    .map(i -> i.conAsignacion(cap.buscar(i.agente()).orElse(null)))
                    .toList();
            avisarConectadosFueraDeBase(cap, agentes, advertencias);

            // 3. Filtro principal: skills seleccionadas
            FiltroSkills.Resultado filtro = FiltroSkills.aplicar(todas, op.skills());
            avisarFiltroSkills(filtro, advertencias);

            // 3b. Excepciones del día: lo exceptuado no se alerta (queda en las advertencias)
            ExcepcionesActivas.Aplicadas aplicadas = op.excepciones().aplicar(filtro.infracciones());
            List<Infraccion> infracciones = aplicadas.alertas();
            avisarExceptuadas(aplicadas.exceptuadas(), advertencias);

            // 3c. Desconexiones: planta del día (Login - Logout) contra este mismo tiempo real
            List<Infraccion> desconectados = revisarDesconexiones(op, agentes, cap, advertencias, problemas);

            // 4. Acumulado del día + Excel
            List<AlertaRegistrada> dia = acumulado.registrar(op.id(), inicio, origen, op.perfil(), infracciones);
            String excelNombre = GeneradorExcel.nombreArchivo(op.nombre(), inicio);
            byte[] excel = null;
            try {
                excel = new GeneradorExcel(op.incluirTodos()).generar(inicio, infracciones, agentes, cap, dia);
            } catch (ReporteExcelException e) {
                LOG.errorf(e, "Fallo generando Excel");
                problemas.add("Excel: " + e.getMessage());
                excelNombre = null;
            }

            // 5. Alertas: en Teams solo los agentes que están en la planta activa (la base);
            //    los demás quedan en el registro del día, el Excel y el resumen de la campaña.
            List<Infraccion> notificables = new ArrayList<>(infracciones.stream().filter(i -> i.asignacion() != null).toList());
            // Las desconexiones van en su bloque aparte de la tarjeta (no cuentan como alertas de tiempo)
            notificables.addAll(desconectados.stream().filter(i -> i.asignacion() != null).toList());
            ResumenAlertas resumen = new ResumenAlertas(op.nombre(), inicio, origen, notificables, excelNombre,
                    op.skills().seleccionadas(), dia.size(),
                    (int) dia.stream().map(AlertaRegistrada::idAgente).distinct().count());
            List<String> enviados = notificar(op, resumen, advertencias, problemas);

            Estado estado = !problemas.isEmpty() ? Estado.PARCIAL
                    : !advertencias.isEmpty() ? Estado.EXITO_CON_ADVERTENCIAS
                    : Estado.EXITO;
            return new Salida(new ResultadoReporte(null, op.id(), op.nombre(), origen, solicitadoPor, inicio, ms(t0), estado,
                    agentes.size(), infracciones.size(), excelNombre, enviados, problemas, advertencias, null),
                    excel, estadosVistos, true);

        } catch (AlertasException | ValidacionException e) {
            return error(op, origen, solicitadoPor, inicio, t0, e.getMessage(), advertencias);
        } catch (IllegalStateException e) {
            // p. ej. no se pudo descifrar el token
            return error(op, origen, solicitadoPor, inicio, t0, e.getMessage(), advertencias);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return error(op, origen, solicitadoPor, inicio, t0, "El reporte se interrumpió porque la aplicación se está cerrando.", advertencias);
        } catch (RuntimeException e) {
            LOG.errorf(e, "Error inesperado en el reporte %s", origen);
            return error(op, origen, solicitadoPor, inicio, t0, "Error inesperado (" + e.getClass().getSimpleName() + "). "
                    + "Revisa logs/covinoc-wolkvox-manager.log", advertencias);
        }
    }

    private Salida error(Instantanea op, OrigenReporte origen, String solicitadoPor, LocalDateTime inicio, Instant t0, String motivo,
                         List<String> advertencias) {
        LOG.warnf("Reporte %s falló: %s", origen, motivo);
        return new Salida(new ResultadoReporte(null, op.id(), op.nombre(), origen, solicitadoPor, inicio, ms(t0), Estado.ERROR,
                0, 0, null, List.of(), List.of(), advertencias, motivo), null, null, false);
    }

    private static ResultadoReporte omitido(Instantanea op, OrigenReporte origen, String solicitadoPor, LocalDateTime inicio,
                                             String motivo) {
        return new ResultadoReporte(null, op.id(), op.nombre(), origen, solicitadoPor, inicio, 0, Estado.OMITIDO, 0, 0, null,
                List.of(), List.of(), List.of(), motivo);
    }

    private long ms(Instant t0) {
        return Duration.between(t0, reloj.instant()).toMillis();
    }

    /** Agentes conectados en Wolkvox que no están en la planta activa: no se notifican, pero se listan. */
    static void avisarConectadosFueraDeBase(PlantaActiva cap, List<Agente> agentes, List<String> advertencias) {
        if (cap.tamano() == 0) {
            return;
        }
        List<String> fuera = agentes.stream().filter(a -> cap.buscar(a).isEmpty())
                .map(a -> Textos.vacio(a.nombre()) ? a.id() : a.id() + " " + a.nombre().trim())
                .distinct().toList();
        if (fuera.isEmpty()) {
            return;
        }
        int max = 30;
        String lista = String.join(", ", fuera.subList(0, Math.min(max, fuera.size())))
                + (fuera.size() > max ? " y " + (fuera.size() - max) + " más" : "");
        advertencias.add(fuera.size() + " persona(s) conectada(s) en Wolkvox no están en la base de la campaña "
                + "(no se notifican en Teams): " + lista + ".");
    }

    private static void avisarExceptuadas(List<Infraccion> exceptuadas, List<String> advertencias) {
        if (exceptuadas.isEmpty()) {
            return;
        }
        String lista = exceptuadas.stream().limit(30)
                .map(i -> i.agente().nombreVisible() + " (" + i.regla() + ")").collect(Collectors.joining(", "));
        advertencias.add(exceptuadas.size() + " alerta(s) no se notificaron por excepciones del día: " + lista
                + (exceptuadas.size() > 30 ? " y " + (exceptuadas.size() - 30) + " más" : "") + ".");
    }

    /** Devuelve las desconexiones que se notifican en este reporte. */
    private List<Infraccion> revisarDesconexiones(Instantanea op, List<Agente> agentes, PlantaActiva cap,
                                                  List<String> advertencias, List<String> problemas) {
        if (agentes.isEmpty()) {
            // Sin nadie en el tiempo real no se cuentan ausencias (fallo de Wolkvox o fin de la jornada)
            return List.of();
        }
        try {
            ServicioDesconexiones.Revision r = desconexiones.revisar(op.id(), agentes, cap, op.excepciones());
            if (r.nuevosAvisos() > 0) {
                advertencias.add(r.nuevosAvisos() + " desconexión(es) de 3 reportes seguidos pasaron a revisión en la campana de avisos.");
            }
            long fuera = r.notificar().stream().filter(i -> i.asignacion() == null).count();
            if (fuera > 0) {
                advertencias.add(fuera + " agente(s) desconectado(s) no se notificaron porque no están en la planta activa.");
            }
            return r.notificar();
        } catch (ValidacionException e) {
            problemas.add("Desconexiones: " + e.getMessage());
        } catch (RuntimeException e) {
            LOG.errorf(e, "Error inesperado revisando desconexiones");
            problemas.add("Desconexiones: error inesperado (" + e.getClass().getSimpleName() + ").");
        }
        return List.of();
    }

    private static void avisarFiltroSkills(FiltroSkills.Resultado filtro, List<String> advertencias) {
        if (!filtro.filtroActivo()) {
            advertencias.add("No hay skills seleccionadas: se reportaron todos los agentes. Elige las skills en la pestaña Skills.");
            return;
        }
        if (filtro.agentesSinSkills() > 0) {
            advertencias.add(filtro.agentesSinSkills() + " agente(s) con alerta no se reportaron porque no se conoce su skill "
                    + "(agrégala en la planta activa o búscala en la pestaña Skills).");
        }
        if (filtro.agentesOtrasSkills() > 0) {
            LOG.debugf("%d agente(s) con alerta son de skills no seleccionadas", filtro.agentesOtrasSkills());
        }
    }

    private List<String> notificar(Instantanea op, ResumenAlertas resumen,
                                   List<String> advertencias, List<String> problemas) throws InterruptedException {
        List<String> enviados = new ArrayList<>();
        if (resumen.infracciones().isEmpty()) {
            return enviados;
        }
        if (!op.enviarTeams()) {
            advertencias.add("El envío a Teams está desactivado en esta operación (no se notificó a nadie).");
            return enviados;
        }
        if (op.webhookCifrado() == null) {
            problemas.add("Teams: la operación no tiene enlace de Teams. Agrégalo en la pestaña General.");
            return enviados;
        }
        List<Notificador> canales;
        try {
            canales = notificadores.para(cifrado.descifrar(op.webhookCifrado()), op.plantilla());
        } catch (ValidacionException | IllegalStateException e) {
            problemas.add("Teams: " + e.getMessage());
            return enviados;
        }
        for (Notificador canal : canales) {
            try {
                canal.notificar(resumen);
                enviados.add(canal.nombre());
            } catch (NotificacionException e) {
                LOG.errorf(e, "Fallo notificando por %s", canal.nombre());
                problemas.add(canal.nombre() + ": " + e.getMessage());
            } catch (RuntimeException e) {
                LOG.errorf(e, "Error inesperado notificando por %s", canal.nombre());
                problemas.add(canal.nombre() + ": error inesperado (" + e.getMessage() + ")");
            }
        }
        return enviados;
    }

    // =====================================================================
    // Base de datos
    // =====================================================================

    Instantanea instantanea(long operacionId) {
        // La planta y las skills se leen aparte: la planta puede venir de otra base de datos
        PlantaActiva planta = servicioPlanta.cargar(operacionId);
        SkillsAgentes skills = servicioSkills.paraReporte(operacionId);
        return QuarkusTransaction.requiringNew().call(() -> instantanea(operacionId, planta, skills));
    }

    private Instantanea instantanea(long operacionId, PlantaActiva planta, SkillsAgentes skills) {
        Operacion op = Operacion.findById(operacionId);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + operacionId + ".");
        }
        Contacto porDefecto = op.coordinadorDefectoCorreo == null ? null
                : new Contacto(op.coordinadorDefectoNombre == null ? op.coordinadorDefectoCorreo : op.coordinadorDefectoNombre,
                op.coordinadorDefectoCorreo);
        return new Instantanea(op.id, op.nombre, op.servidorWolkvox, op.tokenCifrado, op.webhookCifrado,
                op.enviarTeams, op.incluirTodosAgentes, porDefecto, tarjetas.desdeJson(op.plantillaTarjeta),
                servicioReglas.activas(operacionId), planta, skills, nombrePerfil(op), servicioExcepciones.activas(operacionId));
    }

    private static String nombrePerfil(Operacion op) {
        if (op.perfilActivo == null) {
            return null;
        }
        PerfilAlertas p = PerfilAlertas.buscar(op.id, op.perfilActivo);
        return p == null ? null : p.nombre;
    }

    private ResultadoReporte guardar(ResultadoReporte r, byte[] excel, Set<String> estadosVistos) {
        try {
            return QuarkusTransaction.requiringNew().call(() -> {
                Operacion op = Operacion.findById(r.operacionId());
                if (op == null) {
                    return r; // la borraron mientras corría el reporte
                }
                if (estadosVistos != null) {
                    op.estadosVistos = recortar(String.join("\n", estadosVistos), 4000);
                }
                Reporte e = new Reporte();
                e.operacionId = r.operacionId();
                e.origen = r.origen();
                e.solicitadoPor = r.solicitadoPor();
                e.estado = r.estado();
                e.inicio = r.inicio();
                e.duracionMs = r.duracionMs();
                e.agentes = r.agentes();
                e.alertas = r.alertas();
                e.notificaciones = String.join(", ", r.notificaciones());
                e.problemas = recortar(String.join("\n", r.problemas()), 10_000);
                e.advertencias = recortar(String.join("\n", r.advertencias()), 10_000);
                e.motivoError = recortar(r.motivoError(), 2000);
                e.excelNombre = excel == null ? null : r.excelNombre();
                e.excelContenido = excel;
                e.persist();
                return r.conId(e.id);
            });
        } catch (RuntimeException e) {
            LOG.errorf(e, "No se pudo guardar el reporte de la operación %d en el historial", r.operacionId());
            return r;
        }
    }

    @Transactional
    public List<ResultadoReporte> historial(long operacionId, int limite) {
        if (Operacion.findById(operacionId) == null) {
            throw new NoEncontradoException("No existe la operación " + operacionId + ".");
        }
        List<Object[]> filas = Reporte.getEntityManager().createQuery(
                        "select r.id, r.origen, r.estado, r.inicio, r.duracionMs, r.agentes, r.alertas, r.notificaciones, "
                                + "r.problemas, r.advertencias, r.motivoError, r.excelNombre, o.nombre, r.solicitadoPor "
                                + "from Reporte r, Operacion o where o.id = r.operacionId and r.operacionId = ?1 "
                                + "order by r.inicio desc", Object[].class)
                .setParameter(1, operacionId)
                .setMaxResults(Math.max(1, Math.min(limite, 500)))
                .getResultList();
        return filas.stream().map(f -> new ResultadoReporte((Long) f[0], operacionId, (String) f[12],
                (OrigenReporte) f[1], (String) f[13], (LocalDateTime) f[3], (Long) f[4], (Estado) f[2], (Integer) f[5], (Integer) f[6],
                (String) f[11], lineas((String) f[7], ","), lineas((String) f[8], "\n"), lineas((String) f[9], "\n"),
                (String) f[10])).toList();
    }

    @Transactional
    public ArchivoDescarga excel(long reporteId) {
        List<Object[]> filas = Reporte.getEntityManager().createQuery(
                        "select r.excelNombre, r.excelContenido from Reporte r where r.id = ?1", Object[].class)
                .setParameter(1, reporteId).getResultList();
        if (filas.isEmpty() || filas.get(0)[1] == null) {
            throw new NoEncontradoException("Ese reporte no tiene Excel.");
        }
        return new ArchivoDescarga((String) filas.get(0)[0], (byte[]) filas.get(0)[1]);
    }

    /** Todas las noches borra el historial y los turnos más viejos que la retención configurada. */
    @Scheduled(cron = "0 30 3 * * ?", identity = "limpieza-historial")
    @Transactional
    void limpiarHistorial() {
        LocalDateTime limite = LocalDateTime.now(reloj).minusDays(config.reportes().diasRetencion());
        long reportes = Reporte.delete("inicio < ?1", limite);
        long alertasDia = acumulado.limpiar(limite.toLocalDate());
        int turnos = Reporte.getEntityManager().createNativeQuery("DELETE FROM turno_ejecutado WHERE turno < ?1")
                .setParameter(1, limite).executeUpdate();
        LOG.infof("Limpieza: %d reporte(s), %d alerta(s) acumuladas y %d turno(s) anteriores a %s",
                reportes, alertasDia, turnos, limite);
    }

    private static List<String> lineas(String texto, String separador) {
        if (texto == null || texto.isBlank()) {
            return List.of();
        }
        return Arrays.stream(texto.split(separador)).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static String recortar(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
