package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.programador.Turnos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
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

/**
 * Envío automático del avance preview a Teams: cada operación con el envío del avance encendido
 * (aunque sus alertas estén apagadas), en horas fijas del reloj (cada 30 min: 8:00, 8:30...) y solo
 * dentro de su horario.
 */
@ApplicationScoped
public class ProgramadorAvance {

    private static final Logger LOG = Logger.getLogger(ProgramadorAvance.class);

    private record Programacion(int cadaMinutos, String inicio, String fin, LocalDateTime proximo) {
    }

    @Inject
    Instance<ServicioAvance> servicio;

    @Inject
    Clock reloj;

    private final Map<Long, Programacion> programadas = new ConcurrentHashMap<>();
    private final ExecutorService ejecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "avance-automatico");
        t.setDaemon(true);
        return t;
    });

    @Scheduled(every = "60s", delayed = "20s", identity = "resincronizar-avance")
    public void resincronizar() {
        List<Object[]> filas = QuarkusTransaction.requiringNew().call(() -> Operacion.getEntityManager()
                .createQuery("select o.id, o.avanceAutomatico, o.avanceCadaMinutos, o.avanceHoraInicio, o.avanceHoraFin"
                        + " from Operacion o", Object[].class).getResultList());
        LocalDateTime ahora = LocalDateTime.now(reloj);
        Set<Long> vigentes = new HashSet<>();
        for (Object[] f : filas) {
            long id = (Long) f[0];
            if (!(Boolean) f[1]) {
                continue;
            }
            vigentes.add(id);
            int cada = (Integer) f[2];
            String inicio = (String) f[3];
            String fin = (String) f[4];
            programadas.compute(id, (k, actual) -> actual != null && actual.cadaMinutos() == cada
                    && actual.inicio().equals(inicio) && actual.fin().equals(fin)
                    ? actual : new Programacion(cada, inicio, fin, siguiente(ahora, cada, inicio, fin)));
        }
        programadas.keySet().retainAll(vigentes);
    }

    /** Siguiente turno del reloj que caiga dentro del horario. */
    static LocalDateTime siguiente(LocalDateTime desde, int cada, String inicio, String fin) {
        LocalDateTime t = Turnos.siguienteTurno(desde, cada);
        for (int i = 0; i < 24 * 60 / Math.max(cada, 1) + 2; i++) {
            if (ServicioAvance.enHorario(t.toLocalTime(), inicio, fin)) {
                return t;
            }
            t = Turnos.siguienteTurno(t, cada);
        }
        return t;
    }

    @Scheduled(every = "15s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP, identity = "revisar-avance")
    void revisar() {
        revisarEn(LocalDateTime.now(reloj));
    }

    /** Envía los avances cuyo turno ya llegó a esta hora (las pruebas la usan para no esperar al reloj). */
    public void revisarEn(LocalDateTime ahora) {
        for (Map.Entry<Long, Programacion> e : programadas.entrySet()) {
            Programacion p = e.getValue();
            if (ahora.isBefore(p.proximo())) {
                continue;
            }
            Programacion nueva = new Programacion(p.cadaMinutos(), p.inicio(), p.fin(),
                    siguiente(ahora.isAfter(p.proximo()) ? ahora : p.proximo(), p.cadaMinutos(), p.inicio(), p.fin()));
            if (programadas.replace(e.getKey(), p, nueva)) {
                long id = e.getKey();
                ejecutor.submit(() -> {
                    try {
                        servicio.get().enviarTeams(id, List.of(), true);
                        LOG.infof("Avance preview automático enviado (operación %d)", id);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    } catch (Throwable t) {
                        // El error queda en "último envío" de la operación; la programación sigue
                        LOG.warnf("Avance preview automático de la operación %d falló: %s", id, t.getMessage());
                    }
                });
            }
        }
    }

    public Optional<LocalDateTime> proximo(long operacionId) {
        return Optional.ofNullable(programadas.get(operacionId)).map(Programacion::proximo);
    }
}
