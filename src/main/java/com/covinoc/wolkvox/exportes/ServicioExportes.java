package com.covinoc.wolkvox.exportes;

import com.covinoc.wolkvox.campanas.ClienteCampanasWolkvox;
import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.campanas.TipoCampana;
import com.covinoc.wolkvox.error.EnCursoException;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.ExporteCampana;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Exportes de campañas: pide a Wolkvox todos los registros (campaign_15), los convierte a Excel
 * con el nombre estándar y los entrega al navegador. La aplicación no guarda copia del archivo:
 * los temporales se borran al terminar de enviarlo (RNF-09, RF-EXP-16).
 */
@ApplicationScoped
public class ServicioExportes {

    private static final Logger LOG = Logger.getLogger(ServicioExportes.class);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("ddMMyyyy");

    /** Archivo listo para enviar; {@link #archivo()} es temporal y se borra al enviarlo. */
    public record ArchivoExporte(Path archivo, String nombre, ResumenExporte resumen) {
    }

    /** Resultado de una campaña dentro de "Exportar todas". */
    public record ResultadoCampana(String campaignId, String nombreCampana, String archivo, Integer registros,
                                   Integer totalWolkvox, String resultado, String mensaje) {
    }

    public record ArchivoTodas(Path archivo, String nombre, List<ResultadoCampana> resultados) {
    }

    /** Ve el JSON de Wolkvox antes de borrarlo (p. ej. para contar lo gestionado sin otra consulta). */
    @FunctionalInterface
    public interface ConJson {
        void ver(Path json) throws IOException, FuenteDatosException;
    }

    private final Set<String> enCurso = ConcurrentHashMap.newKeySet();

    @Inject
    ClienteCampanasWolkvox wolkvox;

    @Inject
    ConexionOperacion conexiones;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    public ArchivoExporte exportar(long operacionId, long campanaId) throws FuenteDatosException, InterruptedException, IOException {
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        Campana campana = campana(operacionId, campanaId);
        String clave = operacionId + ":" + campanaId;
        if (!enCurso.add(clave)) {
            throw new EnCursoException("Ya se está generando el exporte de la campaña " + campana.campaignId + ". Espera a que termine.");
        }
        try {
            return generar(op, campana, auditoria.usuario(), null);
        } finally {
            enCurso.remove(clave);
        }
    }

    /**
     * Una sola descarga: guarda el Excel en una carpeta de este computador (la de exportes del cierre
     * del día) y deja ver el JSON a {@code conJson}. Devuelve el nombre del archivo guardado.
     */
    public String guardarEnCarpeta(long operacionId, long campanaId, Path carpeta, ConJson conJson, String usuario)
            throws FuenteDatosException, InterruptedException, IOException {
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        Campana campana = campana(operacionId, campanaId);
        String clave = operacionId + ":" + campanaId;
        if (!enCurso.add(clave)) {
            throw new EnCursoException("Ya se está generando el exporte de la campaña " + campana.campaignId + ".");
        }
        try {
            ArchivoExporte a = generar(op, campana, usuario, conJson);
            try {
                Files.createDirectories(carpeta);
                Files.copy(a.archivo(), carpeta.resolve(a.nombre()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(a.archivo());
            }
            return a.nombre();
        } finally {
            enCurso.remove(clave);
        }
    }

    /** Exporta una tras otra todas las campañas de la operación y las entrega en un .zip. */
    public ArchivoTodas exportarTodas(long operacionId) throws FuenteDatosException, InterruptedException, IOException {
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        List<Campana> campanas = QuarkusTransaction.joiningExisting().call(() -> Campana.deOperacion(operacionId));
        if (campanas.isEmpty()) {
            throw new NoEncontradoException("Esta operación no tiene campañas registradas. Agrega una antes de exportar.");
        }
        String clave = operacionId + ":todas";
        if (!enCurso.add(clave)) {
            throw new EnCursoException("Ya se están exportando todas las campañas de esta operación. Espera a que termine.");
        }
        String usuario = auditoria.usuario();
        Path zip = Files.createTempFile("exportes-", ".zip");
        List<ResultadoCampana> resultados = new ArrayList<>();
        int correctos = 0;
        try (ZipOutputStream salida = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (Campana c : campanas) {
                String claveCampana = operacionId + ":" + c.id;
                if (!enCurso.add(claveCampana)) {
                    resultados.add(new ResultadoCampana(c.campaignId, c.nombre, null, null, null, "ERROR",
                            "Ya se estaba generando su exporte por separado; no se incluyó."));
                    continue;
                }
                try {
                    ArchivoExporte a = generar(op, c, usuario, null);
                    try {
                        salida.putNextEntry(new ZipEntry(a.nombre()));
                        Files.copy(a.archivo(), salida);
                        salida.closeEntry();
                    } finally {
                        Files.deleteIfExists(a.archivo());
                    }
                    correctos++;
                    resultados.add(new ResultadoCampana(c.campaignId, c.nombre, a.nombre(), a.resumen().registros(),
                            a.resumen().totalWolkvox(), resultado(a.resumen()).name(), null));
                } catch (FuenteDatosException e) {
                    resultados.add(new ResultadoCampana(c.campaignId, c.nombre, null, null, null, "ERROR", e.getMessage()));
                } finally {
                    enCurso.remove(claveCampana);
                }
            }
        } catch (IOException | RuntimeException | InterruptedException e) {
            Files.deleteIfExists(zip);
            throw e;
        } finally {
            enCurso.remove(clave);
        }
        if (correctos == 0) {
            Files.deleteIfExists(zip);
            throw new FuenteDatosException("No se pudo exportar ninguna campaña. " + resultados.stream()
                    .map(r -> r.campaignId() + ": " + r.mensaje()).reduce((a, b) -> a + " · " + b).orElse(""));
        }
        String nombreZip = "Exportes-" + Textos.recortar(op.nombre(), 80).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                + "-" + FECHA.format(LocalDate.now(reloj)) + ".zip";
        auditoria.registrar("exportar-todas", "operacion=" + operacionId + " correctas=" + correctos + " de=" + campanas.size());
        return new ArchivoTodas(zip, nombreZip, resultados);
    }

    /** Códigos de actividad de una operación para un día; {@code reintentar}: si salió del respaldo, desde cuándo volver a pedirlos. */
    private record CodigosDelDia(LocalDate dia, CodigosActividad codigos, long reintentar) {
    }

    /** Los códigos cambian por operación: se piden a Wolkvox una vez al día y sirven para todos los exportes del día. */
    private final java.util.Map<Long, CodigosDelDia> codigosDelDia = new java.util.concurrent.ConcurrentHashMap<>();

    CodigosActividad codigosActividad(ConexionOperacion.Datos op) throws InterruptedException {
        LocalDate hoy = LocalDate.now(reloj);
        CodigosDelDia c = codigosDelDia.get(op.id());
        if (c != null && c.dia().equals(hoy) && (c.reintentar() == 0 || c.reintentar() > System.currentTimeMillis())) {
            return c.codigos();
        }
        try {
            CodigosActividad codigos = wolkvox.codigosActividad(op.servidor(), op.token());
            codigosDelDia.put(op.id(), new CodigosDelDia(hoy, codigos, 0));
            LOG.infof("Códigos de actividad de la operación %d guardados para los exportes de hoy (%s)", op.id(), hoy);
            return codigos;
        } catch (FuenteDatosException e) {
            // El exporte no se detiene: DESC1 y DESC2 salen del archivo de respaldo y se reintenta en 15 minutos
            LOG.warnf("No se pudieron leer los códigos de actividad de Wolkvox (operación %d): %s. Se usa codigos-actividad.csv.",
                    op.id(), e.getMessage());
            CodigosActividad anteriores = c != null && c.reintentar() == 0 ? c.codigos() : CodigosActividad.respaldo();
            codigosDelDia.put(op.id(), new CodigosDelDia(hoy, anteriores, System.currentTimeMillis() + 15 * 60_000L));
            return anteriores;
        }
    }

    /** Envía el archivo temporal y lo borra, aunque el envío falle. */
    public static void enviarYBorrar(Path archivo, OutputStream salida) throws IOException {
        try {
            long bytes = Files.copy(archivo, salida);
            LOG.infof("Archivo enviado al navegador: %d bytes", bytes);
        } catch (IOException | RuntimeException e) {
            LOG.warnf("No se pudo enviar el archivo al navegador (%s): %s", e.getClass().getName(), e.getMessage());
            throw e;
        } finally {
            Files.deleteIfExists(archivo);
        }
    }

    private ArchivoExporte generar(ConexionOperacion.Datos op, Campana c, String usuario, ConJson conJson)
            throws FuenteDatosException, InterruptedException, IOException {
        String nombre = NombreExporte.generar(c.campaignId, TipoCampana.desde(c.tipoWolkvox), c.nombre, LocalDate.now(reloj));
        Path json = Files.createTempFile("wolkvox-exporte-", ".json");
        Path xlsx = null;
        try {
            CodigosActividad codigos = codigosActividad(op);
            wolkvox.descargarExporte(op.servidor(), op.token(), c.campaignId, json);
            if (conJson != null) {
                conJson.ver(json);
            }
            xlsx = Files.createTempFile("exporte-", ".xlsx");
            ResumenExporte resumen = ConversionExporte.convertir(json, xlsx, codigos,
                    ConversionExporte.formato(TipoCampana.desde(c.tipoWolkvox)));
            registrar(op.id(), c, nombre, usuario, resumen, resultado(resumen), resumen.posiblementeIncompleto()
                    ? "Wolkvox informó " + (resumen.totalWolkvox() == null ? "un total desconocido" : resumen.totalWolkvox() + " registros")
                    + " y llegaron " + resumen.registros() + "." : null);
            LOG.infof("Exporte de la campaña %s (%s): %d registros", c.campaignId, nombre, resumen.registros());
            return new ArchivoExporte(xlsx, nombre, resumen);
        } catch (FuenteDatosException | IOException | RuntimeException e) {
            if (xlsx != null) {
                Files.deleteIfExists(xlsx);
            }
            // La misma referencia sale en la pantalla y en el log, para encontrar el detalle
            String referencia = "EXP-" + UUID.randomUUID().toString().substring(0, 6);
            String mensaje = (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + " (referencia " + referencia + ")";
            if (e instanceof FuenteDatosException) {
                LOG.warnf("Exporte fallido %s: operación %d, campaña %s: %s%s", referencia, op.id(), c.campaignId, e.getMessage(),
                        e.getCause() == null ? "" : " [causa: " + e.getCause() + "]");
            } else {
                LOG.errorf(e, "Exporte fallido %s: operación %d, campaña %s", referencia, op.id(), c.campaignId);
            }
            registrar(op.id(), c, nombre, usuario, null, ExporteCampana.Resultado.ERROR, Textos.recortar(mensaje, 900));
            if (e instanceof FuenteDatosException) {
                throw new FuenteDatosException(mensaje, e);
            }
            throw e;
        } finally {
            Files.deleteIfExists(json);
        }
    }

    private static ExporteCampana.Resultado resultado(ResumenExporte r) {
        return r.posiblementeIncompleto() ? ExporteCampana.Resultado.INCOMPLETO : ExporteCampana.Resultado.COMPLETO;
    }

    private void registrar(long operacionId, Campana c, String archivo, String usuario, ResumenExporte resumen,
                           ExporteCampana.Resultado resultado, String mensaje) {
        QuarkusTransaction.requiringNew().run(() -> {
            ExporteCampana e = new ExporteCampana();
            e.operacionId = operacionId;
            e.campanaId = c.id;
            e.campaignId = c.campaignId;
            e.nombreCampana = c.nombre;
            e.archivo = archivo;
            e.usuario = usuario;
            e.fechaHora = LocalDateTime.now(reloj);
            e.registros = resumen == null ? null : resumen.registros();
            e.totalWolkvox = resumen == null ? null : resumen.totalWolkvox();
            e.resultado = resultado;
            e.mensaje = mensaje;
            e.persist();
        });
        auditoria.registrar("exportar-campana", "operacion=" + operacionId + " campana=" + c.campaignId + " resultado=" + resultado
                + (resumen == null ? "" : " registros=" + resumen.registros() + " total_wolkvox=" + resumen.totalWolkvox()));
    }

    private static Campana campana(long operacionId, long campanaId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            Campana c = Campana.findById(campanaId);
            if (c == null || c.operacionId != operacionId) {
                throw new NoEncontradoException("La campaña ya no está registrada en esta operación.");
            }
            return c;
        });
    }
}
