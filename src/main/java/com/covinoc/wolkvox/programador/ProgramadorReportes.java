package com.covinoc.wolkvox.programador;

import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.operacion.OperacionCambiada;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.reporte.ServicioReporte;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.scheduler.Scheduled;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Reportes automáticos de todas las operaciones activas, cada una con su periodicidad y en
 * horas fijas del reloj (ver {@link Turnos}).
 * <p>
 * Revisa el reloj cada segundo (así cumple aunque el equipo se suspenda o cambie la hora) y
 * corre cada reporte en su propio hilo, para que una operación lenta no atrase a las demás.
 * Antes de ejecutar un turno lo reserva en la base de datos: si la aplicación corre en varios
 * servidores en la nube, solo uno hace cada reporte.
 */
@ApplicationScoped
public class ProgramadorReportes {

    private static final Logger LOG = Logger.getLogger(ProgramadorReportes.class);

    private record Programacion(int periodicidadMinutos, LocalDateTime proximo) {
    }

    @Inject
    ServicioReporte reportes;

    @Inject
    Clock reloj;

    private final Map<Long, Programacion> programadas = new ConcurrentHashMap<>();
    private ExecutorService ejecutor;

    void alIniciar(@Observes StartupEvent evento) {
        ejecutor = Executors.newFixedThreadPool(4, r -> {
            Thread hilo = new Thread(r, "reporte-automatico");
            hilo.setDaemon(true);
            return hilo;
        });
        resincronizar();
    }

    @PreDestroy
    void detener() {
        if (ejecutor != null) {
            ejecutor.shutdown();
            try {
                if (!ejecutor.awaitTermination(90, TimeUnit.SECONDS)) {
                    ejecutor.shutdownNow();
                }
            } catch (InterruptedException e) {
                ejecutor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    /** Al guardar cambios de una operación se reprograma de inmediato. */
    void alCambiar(@Observes(during = TransactionPhase.AFTER_SUCCESS) OperacionCambiada evento) {
        resincronizar();
    }

    /** También cada minuto, por si otro servidor cambió algo en la base de datos. */
    @Scheduled(every = "60s", delayed = "60s", identity = "resincronizar-programacion")
    void resincronizar() {
        List<Object[]> filas = QuarkusTransaction.requiringNew().call(() -> Operacion.getEntityManager()
                .createQuery("select o.id, o.activa, o.periodicidadMinutos from Operacion o", Object[].class)
                .getResultList());
        LocalDateTime ahora = LocalDateTime.now(reloj);
        Set<Long> activas = new HashSet<>();
        for (Object[] f : filas) {
            long id = (Long) f[0];
            boolean activa = (Boolean) f[1];
            int periodicidad = (Integer) f[2];
            if (!activa) {
                continue;
            }
            activas.add(id);
            programadas.compute(id, (k, actual) -> actual != null && actual.periodicidadMinutos() == periodicidad
                    ? actual
                    : new Programacion(periodicidad, Turnos.siguienteTurno(ahora, periodicidad)));
        }
        programadas.keySet().retainAll(activas);
    }

    @Scheduled(every = "1s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP, identity = "revisar-turnos")
    void revisarTurnos() {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        for (Map.Entry<Long, Programacion> e : programadas.entrySet()) {
            Programacion p = e.getValue();
            if (ahora.isBefore(p.proximo())) {
                continue;
            }
            LocalDateTime turno = p.proximo();
            // Desde el turno o desde ahora (si el equipo estuvo suspendido): nunca se repite un turno
            LocalDateTime siguiente = Turnos.siguienteTurno(ahora.isAfter(turno) ? ahora : turno, p.periodicidadMinutos());
            if (programadas.replace(e.getKey(), p, new Programacion(p.periodicidadMinutos(), siguiente))) {
                long id = e.getKey();
                ejecutor.submit(() -> ejecutarTurno(id, turno));
            }
        }
    }

    private void ejecutarTurno(long operacionId, LocalDateTime turno) {
        try {
            if (reservarTurno(operacionId, turno)) {
                reportes.ejecutar(operacionId, OrigenReporte.AUTOMATICO);
            } else {
                LOG.debugf("El turno %s de la operación %d ya lo tomó otro servidor", turno, operacionId);
            }
        } catch (Throwable t) {
            // Un error nunca debe detener la programación de los siguientes reportes
            LOG.errorf(t, "Error en el reporte automático de la operación %d (%s)", operacionId, turno);
        }
    }

    private boolean reservarTurno(long operacionId, LocalDateTime turno) {
        try {
            return QuarkusTransaction.requiringNew().call(() -> Operacion.getEntityManager()
                    .createNativeQuery("INSERT INTO turno_ejecutado (operacion_id, turno) VALUES (?1, ?2)")
                    .setParameter(1, operacionId)
                    .setParameter(2, turno)
                    .executeUpdate() == 1);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public Optional<LocalDateTime> proximo(long operacionId) {
        return Optional.ofNullable(programadas.get(operacionId)).map(Programacion::proximo);
    }
}
