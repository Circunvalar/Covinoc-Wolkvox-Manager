package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.persistencia.ObservacionCampana;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Escribe Bitacora-app.xlsx (todas las filas de la app, tras cada cambio) y Bitacora-consolidada.xlsx
 * (manual + app, cada 30 minutos o a pedido) en la carpeta de salida (la sincronizada con OneDrive).
 * Cada archivo se arma primero fuera de esa carpeta y luego reemplaza al anterior de una vez, para que
 * OneDrive nunca suba un archivo a medio escribir. La bitácora manual solo se lee.
 */
@ApplicationScoped
public class EscritorBitacora {

    private static final Logger LOG = Logger.getLogger(EscritorBitacora.class);
    public static final String ARCHIVO_APP = "Bitacora-app.xlsx";
    public static final String ARCHIVO_CONSOLIDADO = "Bitacora-consolidada.xlsx";

    /** Reemplazo del archivo de destino (en pruebas simula un archivo abierto). */
    @FunctionalInterface
    interface Reemplazo {
        void mover(Path origen, Path destino) throws IOException;
    }

    @Inject
    Clock reloj;

    @ConfigProperty(name = "bitacora.carpeta-trabajo", defaultValue = "datos")
    String carpetaTrabajo;

    private volatile Reemplazo reemplazo;

    void usarReemplazo(Reemplazo r) {
        this.reemplazo = r;
    }

    void alCambiar(@Observes CambioBitacora cambio) {
        try {
            escribirApp();
        } catch (RuntimeException e) {
            LOG.warnf("No se pudo actualizar la bitácora: %s", e.getMessage());
        }
    }

    /** Reintenta cada 2 minutos si un archivo quedó pendiente (estaba abierto). */
    @Scheduled(every = "2m", identity = "bitacora-pendiente", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void reintentar() {
        boolean pendiente = QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().pendienteEscribir);
        if (pendiente) {
            escribirApp();
        }
    }

    /** Cada 30 minutos: reescribe la de la app (para que aparezcan los PDT) y empareja con la manual. */
    @Scheduled(every = "30m", delayed = "1m", identity = "bitacora-emparejar", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void programado() {
        escribirApp();
        emparejar();
    }

    /** Escribe Bitacora-app.xlsx. Devuelve false si no hay carpeta de salida o el archivo está abierto. */
    public synchronized boolean escribirApp() {
        AjustesBitacora a = ajustes();
        if (vacio(a.carpetaSalida)) {
            return false;
        }
        boolean ok = escribir(filasApp(), Path.of(a.carpetaSalida).resolve(ARCHIVO_APP));
        guardarEstado(ok);
        return ok;
    }

    /** Arma Bitacora-consolidada.xlsx: manual + app, sin repetidos (gana la app). */
    public synchronized String emparejar() {
        AjustesBitacora a = ajustes();
        if (vacio(a.carpetaSalida)) {
            return "Falta la carpeta de salida de la bitácora.";
        }
        List<FilaExcel> manual = List.of();
        String aviso = null;
        if (!vacio(a.rutaManual)) {
            try {
                manual = BitacoraManual.leer(Path.of(a.rutaManual));
            } catch (IOException | RuntimeException e) {
                aviso = "No se pudo leer la bitácora manual: " + Textos.recortar(e.getMessage(), 300);
                LOG.warn(aviso);
            }
        }
        if (aviso != null) {
            guardarError(aviso);
            return aviso;
        }
        boolean ok = escribir(consolidar(manual, filasApp()), Path.of(a.carpetaSalida).resolve(ARCHIVO_CONSOLIDADO));
        if (ok) {
            QuarkusTransaction.requiringNew().run(() -> {
                AjustesBitacora x = AjustesBitacora.actuales();
                x.ultimoEmparejado = LocalDateTime.now(reloj);
                x.ultimoError = null;
            });
            return null;
        }
        return "La bitácora consolidada está abierta; se reintenta en 2 minutos.";
    }

    /** Manual + app; de la manual se quitan las filas que la app ya tiene; orden por fecha y hora de inicio. */
    static List<FilaExcel> consolidar(List<FilaExcel> manual, List<FilaExcel> app) {
        Set<String> claves = app.stream().map(FilaExcel::clave).collect(Collectors.toSet());
        List<FilaExcel> todas = new ArrayList<>();
        manual.stream().filter(f -> !claves.contains(f.clave())).forEach(todas::add);
        todas.addAll(app);
        todas.sort(Comparator.comparing((FilaExcel f) -> fecha(f.valores().get(FilaExcel.FECHA)), Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(f -> FilaExcel.minutos(f.valores().get(FilaExcel.HORA_INICIO))));
        return todas;
    }

    List<FilaExcel> filasApp() {
        LocalDateTime ahora = LocalDateTime.now(reloj);
        return QuarkusTransaction.requiringNew().call(() -> {
            List<FilaBitacora> filas = FilaBitacora.list("order by fecha, horaInicio, id");
            Map<String, String> observaciones = new HashMap<>();
            for (ObservacionCampana o : ObservacionCampana.<ObservacionCampana>listAll()) {
                observaciones.put(o.fecha + "|" + o.campanaId, o.texto);
            }
            return filas.stream()
                    .map(f -> FilaExcel.desdeApp(f, observaciones.getOrDefault(f.fecha + "|" + f.campanaId, ""), ahora))
                    .toList();
        });
    }

    private boolean escribir(List<FilaExcel> filas, Path destino) {
        Path trabajo = Path.of(carpetaTrabajo);
        Path temporal = null;
        try {
            Files.createDirectories(trabajo);
            temporal = Files.createTempFile(trabajo, "bitacora-", ".xlsx");
            ExcelBitacora.escribir(filas, temporal);
            Reemplazo r = reemplazo != null ? reemplazo : EscritorBitacora::moverReal;
            r.mover(temporal, destino);
            temporal = null;
            return true;
        } catch (FileSystemException e) {
            LOG.warnf("Bitácora pendiente de escribir: %s está abierto (%s)", destino.getFileName(), e.getClass().getSimpleName());
            QuarkusTransaction.requiringNew().run(() -> {
                AjustesBitacora a = AjustesBitacora.actuales();
                a.pendienteEscribir = true;
                a.ultimoError = destino.getFileName() + " está abierto o bloqueado; se reintenta cada 2 minutos.";
            });
            return false;
        } catch (IOException e) {
            guardarError("No se pudo escribir " + destino.getFileName() + ": " + Textos.recortar(e.getMessage(), 300));
            return false;
        } finally {
            if (temporal != null) {
                try {
                    Files.deleteIfExists(temporal);
                } catch (IOException ignored) {
                    // se limpia en la próxima
                }
            }
        }
    }

    private static void moverReal(Path origen, Path destino) throws IOException {
        Files.move(origen, destino, StandardCopyOption.REPLACE_EXISTING);
    }

    private void guardarEstado(boolean ok) {
        if (ok) {
            QuarkusTransaction.requiringNew().run(() -> {
                AjustesBitacora a = AjustesBitacora.actuales();
                a.pendienteEscribir = false;
                if (a.ultimoError != null && a.ultimoError.contains(ARCHIVO_APP)) {
                    a.ultimoError = null;
                }
            });
        }
    }

    private void guardarError(String error) {
        QuarkusTransaction.requiringNew().run(() -> AjustesBitacora.actuales().ultimoError = Textos.recortar(error, 1000));
    }

    private static AjustesBitacora ajustes() {
        return QuarkusTransaction.requiringNew().call(() -> {
            AjustesBitacora a = AjustesBitacora.actuales();
            AjustesBitacora copia = new AjustesBitacora();
            copia.rutaManual = a.rutaManual;
            copia.carpetaSalida = a.carpetaSalida;
            copia.carpetaExportes = a.carpetaExportes;
            copia.pausaSegundos = a.pausaSegundos;
            return copia;
        });
    }

    private static LocalDate fecha(String texto) {
        try {
            return LocalDate.parse(texto, FilaExcel.DIA);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }
}
