package com.covinoc.wolkvox.cargue;

import com.covinoc.wolkvox.bitacora.CambioBitacora;
import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Carga las bases a Wolkvox: una cola por operación (un envío a la vez por token), bloques de hasta
 * 10.000, pausa tras cada confirmación. Si Wolkvox rechaza, espera 60 s y reintenta (hasta 3 veces);
 * si el resultado es incierto, la base queda en REVISAR sin reintentar para no duplicar registros.
 */
@ApplicationScoped
public class MotorCargue {

    private static final Logger LOG = Logger.getLogger(MotorCargue.class);
    static final int REINTENTOS = 3;
    static final Duration ESPERA_RECHAZO = Duration.ofSeconds(60);

    /** Envío de un bloque (en pruebas se reemplaza). */
    @FunctionalInterface
    interface Enviador {
        ResultadoEnvio enviar(String servidor, String token, FormatoBase formato, String campaignId, List<ObjectNode> registros);
    }

    @Inject
    ClienteCargueWolkvox cliente;

    @Inject
    Event<CambioBitacora> cambios;

    private final Executor hilos = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<Long, CompletableFuture<Void>> colas = new ConcurrentHashMap<>();
    /** Espera pendiente antes del próximo envío de cada operación. */
    private final Map<Long, Duration> esperaPendiente = new ConcurrentHashMap<>();
    private volatile Pausa pausa;
    private volatile Enviador enviador;

    void usarPausa(Pausa p) {
        this.pausa = p;
    }

    void usarEnviador(Enviador e) {
        this.enviador = e;
    }

    /** Al arrancar: lo que quedó a medias (la app se cerró) pasa a REVISAR. */
    void alArrancar(@Observes StartupEvent e) {
        alIniciar();
    }

    void alIniciar() {
        int n = QuarkusTransaction.requiringNew().call(() -> {
            List<FilaBitacora> pendientes = FilaBitacora.enEstado(FilaBitacora.Estado.EN_COLA, FilaBitacora.Estado.CARGANDO);
            for (FilaBitacora f : pendientes) {
                f.estadoCargue = FilaBitacora.Estado.REVISAR;
                f.mensaje = "La app se cerró durante el cargue: se confirmaron " + f.bloquesConfirmados + " de " + f.bloquesTotal
                        + " bloques. Revisa en Wolkvox cuántos registros entraron antes de volver a cargar.";
            }
            return pendientes.size();
        });
        if (n > 0) {
            LOG.warnf("%d cargue(s) quedaron a medias al cerrar la app: pasan a REVISAR", n);
        }
    }

    /** Pone la base en la cola de su operación. La fila ya debe estar en EN_COLA. */
    public void encolar(ConexionOperacion.Datos op, long filaId, String campaignId, Path csv, FormatoBase formato) {
        colas.compute(op.id(), (id, cola) -> (cola == null ? CompletableFuture.<Void>completedFuture(null) : cola)
                .thenRunAsync(() -> cargar(op, filaId, campaignId, csv, formato), hilos)
                .exceptionally(t -> {
                    LOG.errorf(t, "Cargue interrumpido (fila %d)", filaId);
                    actualizar(filaId, f -> {
                        f.estadoCargue = FilaBitacora.Estado.REVISAR;
                        f.mensaje = "El cargue se interrumpió por un error interno; revisa en Wolkvox cuántos registros entraron.";
                    });
                    return null;
                }));
    }

    /** Espera a que la cola de la operación termine (pruebas y cierre ordenado). */
    void esperar(long operacionId) {
        CompletableFuture<Void> c = colas.get(operacionId);
        if (c != null) {
            c.join();
        }
    }

    public boolean ocupada(long operacionId) {
        CompletableFuture<Void> c = colas.get(operacionId);
        return c != null && !c.isDone();
    }

    private void cargar(ConexionOperacion.Datos op, long filaId, String campaignId, Path csv, FormatoBase formato) {
        String archivo = csv.getFileName().toString();
        actualizar(filaId, f -> f.estadoCargue = FilaBitacora.Estado.CARGANDO);
        Iterator<List<ObjectNode>> bloques;
        try {
            bloques = ValidadorBase.leer(csv, formato);
        } catch (java.io.IOException e) {
            actualizar(filaId, f -> {
                f.estadoCargue = FilaBitacora.Estado.ERROR;
                f.mensaje = "No se pudo leer " + archivo + ": " + e.getMessage();
            });
            return;
        }
        int numero = 0;
        while (bloques.hasNext()) {
            List<ObjectNode> bloque = bloques.next();
            numero++;
            int intentos = 0;
            while (true) {
                if (!esperarTurno(op.id())) {
                    marcarRevisar(filaId, numero, "Se interrumpió la espera entre envíos.");
                    return;
                }
                ResultadoEnvio r = enviador().enviar(op.servidor(), op.token(), formato, campaignId, bloque);
                if (r instanceof ResultadoEnvio.Confirmado c) {
                    esperaPendiente.put(op.id(), Duration.ofSeconds(pausaSegundos()));
                    actualizar(filaId, f -> {
                        f.registrosCargados += c.registros();
                        f.bloquesConfirmados++;
                    });
                    LOG.infof("Cargue %s a la campaña %s: bloque %d confirmado (%d registros)", archivo, campaignId, numero, c.registros());
                    break;
                }
                if (r instanceof ResultadoEnvio.Incierto x) {
                    esperaPendiente.put(op.id(), Duration.ofSeconds(pausaSegundos()));
                    marcarRevisar(filaId, numero, x.motivo());
                    return;
                }
                if (r instanceof ResultadoEnvio.DatosRechazados d) {
                    esperaPendiente.put(op.id(), Duration.ofSeconds(pausaSegundos()));
                    int n = numero;
                    actualizar(filaId, f -> {
                        f.registrosCargados += d.aceptados();
                        f.estadoCargue = FilaBitacora.Estado.ERROR;
                        f.mensaje = "Wolkvox no aceptó los datos del bloque " + n + ": entraron " + d.aceptados() + " de "
                                + (d.aceptados() + d.rechazados()) + " registros. Motivos de Wolkvox: " + d.motivo()
                                + " Corrige la base antes de volver a cargarla.";
                    });
                    LOG.infof("Cargue %s a la campaña %s: Wolkvox rechazó %d registro(s) del bloque %d por sus datos (aceptó %d)",
                            archivo, campaignId, d.rechazados(), numero, d.aceptados());
                    return;
                }
                ResultadoEnvio.Rechazado rechazo = (ResultadoEnvio.Rechazado) r;
                esperaPendiente.put(op.id(), ESPERA_RECHAZO);
                if (intentos++ >= REINTENTOS) {
                    int n = numero;
                    actualizar(filaId, f -> {
                        f.estadoCargue = FilaBitacora.Estado.ERROR;
                        f.mensaje = "Wolkvox rechazó el bloque " + n + " después de " + REINTENTOS + " reintentos: " + rechazo.motivo();
                    });
                    return;
                }
                LOG.infof("Cargue %s: Wolkvox rechazó el bloque %d (%s); reintento %d de %d", archivo, numero, rechazo.motivo(),
                        intentos, REINTENTOS);
            }
        }
        actualizar(filaId, f -> {
            if (f.estadoCargue == FilaBitacora.Estado.EN_COLA) {
                return; // otra base de la misma campaña entró a la cola: ella decide el estado final
            }
            if (f.bloquesConfirmados >= f.bloquesTotal) {
                f.estadoCargue = FilaBitacora.Estado.CARGADA;
                f.mensaje = null;
            } else {
                // Una base anterior de esta campaña no terminó: la fila no está completa
                f.estadoCargue = FilaBitacora.Estado.REVISAR;
                f.mensaje = "Se confirmaron " + f.bloquesConfirmados + " de " + f.bloquesTotal + " bloques de las bases de esta "
                        + "campaña hoy." + (f.mensaje == null ? "" : " Antes: " + f.mensaje);
            }
        });
    }

    private void marcarRevisar(long filaId, int bloque, String motivo) {
        actualizar(filaId, f -> {
            f.estadoCargue = FilaBitacora.Estado.REVISAR;
            f.mensaje = "El bloque " + bloque + " quedó sin confirmar (" + motivo + "). Revisa en Wolkvox cuántos registros "
                    + "entraron antes de volver a cargar: se confirmaron " + f.registrosCargados + ".";
        });
    }

    private boolean esperarTurno(long operacionId) {
        Duration d = esperaPendiente.remove(operacionId);
        if (d == null || d.isZero()) {
            return true;
        }
        try {
            (pausa != null ? pausa : (Pausa) x -> Thread.sleep(x.toMillis())).esperar(d);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private int pausaSegundos() {
        return QuarkusTransaction.requiringNew().call(() -> com.covinoc.wolkvox.persistencia.AjustesBitacora.actuales().pausaSegundos);
    }

    private Enviador enviador() {
        return enviador != null ? enviador : cliente::agregar;
    }

    private void actualizar(long filaId, Consumer<FilaBitacora> cambio) {
        QuarkusTransaction.requiringNew().run(() -> {
            FilaBitacora f = FilaBitacora.findById(filaId);
            if (f != null) {
                cambio.accept(f);
            }
        });
        try {
            cambios.fire(new CambioBitacora());
        } catch (RuntimeException e) {
            LOG.warnf("No se pudo avisar el cambio de la bitácora: %s", e.getMessage());
        }
    }
}
