package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.avance.ConteoAvance;
import com.covinoc.wolkvox.avance.ModoAvance;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.exportes.ServicioExportes;
import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Cierre del día: por cada campaña activa hoy, una sola consulta campaign_15 da el TOTAL GESTIONADO
 * de la bitácora y el exporte en Excel (guardado en la carpeta de exportes de este computador).
 * Automático desde las 17:00, o a la hora final de la campaña si es más tarde; también a pedido.
 */
@ApplicationScoped
public class CierreDia {

    private static final Logger LOG = Logger.getLogger(CierreDia.class);
    public static final LocalTime HORA_CIERRE = LocalTime.of(17, 0);
    public static final String AUTOMATICO = "automático";

    public record Resultado(long campanaId, String campaignId, Integer gestionados, String archivo, String error) {
    }

    @Inject
    ServicioExportes exportes;

    @Inject
    Clock reloj;

    @Inject
    Event<CambioBitacora> cambios;

    /** Campañas ya cerradas hoy por el automático (también las marcadas a mano, que no tienen fila). */
    private final Map<Long, LocalDate> cerradas = new ConcurrentHashMap<>();

    @Scheduled(every = "60s", identity = "cierre-dia", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void programado() {
        revisarEn(LocalDateTime.now(reloj));
    }

    void revisarEn(LocalDateTime ahora) {
        if (ahora.toLocalTime().isBefore(HORA_CIERRE)) {
            return;
        }
        LocalDate hoy = ahora.toLocalDate();
        List<Long> pendientes = QuarkusTransaction.requiringNew().call(() -> {
            List<Long> ids = new ArrayList<>();
            for (Campana c : Campana.<Campana>list("activaDia", hoy)) {
                if (hoy.equals(cerradas.get(c.id))) {
                    continue;
                }
                FilaBitacora f = FilaBitacora.buscar(hoy, c.id).orElse(null);
                if (f != null && f.descargaInforme != null && !f.descargaInforme.isBlank()) {
                    continue;
                }
                LocalTime cierre = HORA_CIERRE;
                if (f != null) {
                    try {
                        LocalTime fin = LocalTime.parse(f.horaFinal);
                        cierre = fin.isAfter(cierre) ? fin : cierre;
                    } catch (RuntimeException ignored) {
                        // hora inválida: a las 17:00
                    }
                }
                if (!ahora.toLocalTime().isBefore(cierre)) {
                    ids.add(c.id);
                }
            }
            return ids;
        });
        if (pendientes.isEmpty()) {
            return;
        }
        try {
            pendientes.forEach(id -> cerradas.put(id, hoy));
            cerrar(pendientes, AUTOMATICO);
        } catch (ValidacionException e) {
            pendientes.forEach(cerradas::remove);
            LOG.warnf("Cierre del día no ejecutado: %s", e.getMessage());
        }
    }

    /** Cierra las campañas indicadas (una consulta a Wolkvox por campaña, una tras otra). */
    public List<Resultado> cerrar(List<Long> campanaIds, String usuario) {
        if (campanaIds == null || campanaIds.isEmpty()) {
            throw new ValidacionException("Selecciona al menos una campaña.");
        }
        String ruta = QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().carpetaExportes);
        if (ruta == null || ruta.isBlank() || !Files.isDirectory(Path.of(ruta))) {
            throw new ValidacionException("Configura primero la carpeta de exportes (en Bitácora) con una carpeta que exista en este computador.");
        }
        Path carpeta = Path.of(ruta);
        LocalDate hoy = LocalDate.now(reloj);
        List<Resultado> resultados = new ArrayList<>();
        for (long id : campanaIds) {
            Campana c = QuarkusTransaction.requiringNew().call(() -> Campana.<Campana>findById(id));
            if (c == null) {
                resultados.add(new Resultado(id, "", null, null, "La campaña ya no está registrada."));
                continue;
            }
            AtomicReference<Integer> gestionados = new AtomicReference<>();
            AtomicReference<String> errorConteo = new AtomicReference<>();
            String archivo = null;
            String error = null;
            try {
                archivo = exportes.guardarEnCarpeta(c.operacionId, c.id, carpeta, json -> {
                    try {
                        gestionados.set(ConteoAvance.contar(c.campaignId, c.nombre, ModoAvance.desde(c.modoAvance), json).gestionados());
                    } catch (FuenteDatosException | IOException e) {
                        errorConteo.set(e.getMessage());
                    }
                }, usuario);
                if (errorConteo.get() != null) {
                    error = "El exporte se guardó, pero no se pudo contar lo gestionado: " + errorConteo.get();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                error = "Se interrumpió el cierre.";
            } catch (FuenteDatosException | IOException | RuntimeException e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
            String err = error == null ? null : Textos.recortar(error, 900);
            Integer total = gestionados.get();
            boolean exporteOk = archivo != null;
            QuarkusTransaction.requiringNew().run(() -> FilaBitacora.buscar(hoy, id).ifPresent(f -> {
                f.descargaInforme = exporteOk ? "OK" : "ERROR";
                if (total != null) {
                    f.totalGestionado = total;
                }
                if (err != null) {
                    f.mensaje = err;
                }
            }));
            LOG.infof("Cierre del día campaña %s: %s%s", c.campaignId, exporteOk ? "exporte guardado" : "error",
                    total == null ? "" : ", " + total + " gestionados");
            resultados.add(new Resultado(id, c.campaignId, total, archivo, err));
        }
        cambios.fire(new CambioBitacora());
        return resultados;
    }
}
