package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.campanas.TipoCampana;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.persistencia.ObservacionCampana;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Lo que la pantalla de Bitácora consulta y cambia: filas del día, observaciones, campañas activas y ajustes. */
@ApplicationScoped
public class ServicioBitacora {

    public static final int PAUSA_MINIMA = 5;
    public static final int PAUSA_MAXIMA = 300;

    public record Ajustes(String rutaManual, String carpetaSalida, String carpetaExportes, Integer pausaSegundos) {
    }

    public record Estado(LocalDateTime ultimoEmparejado, boolean pendienteEscribir, String ultimoError) {
    }

    public record CampanaActiva(long campanaId, long operacionId, String operacion, String campaignId, String nombre, String tipo,
                                boolean conBase) {
    }

    public record Dia(LocalDate fecha, List<VistaFila> filas, List<CampanaActiva> activas, Ajustes ajustes, Estado estado) {
    }

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    @Inject
    Event<CambioBitacora> cambios;

    public LocalDate hoy() {
        return LocalDate.now(reloj);
    }

    public Dia dia(LocalDate fecha) {
        LocalDate f = fecha == null ? hoy() : fecha;
        return QuarkusTransaction.requiringNew().call(() -> {
            List<FilaBitacora> filas = FilaBitacora.delDia(f);
            List<CampanaActiva> activas = new ArrayList<>();
            Map<Long, String> operaciones = new HashMap<>();
            for (Campana c : Campana.<Campana>list("activaDia = ?1 order by operacionId, campaignId", f)) {
                String op = operaciones.computeIfAbsent(c.operacionId, id -> {
                    Operacion o = Operacion.findById(id);
                    return o == null ? "" : o.nombre;
                });
                boolean conBase = filas.stream().anyMatch(x -> x.campanaId.equals(c.id));
                activas.add(new CampanaActiva(c.id, c.operacionId, op, c.campaignId, c.nombre,
                        TipoCampana.desde(c.tipoWolkvox).textoArchivo(), conBase));
            }
            AjustesBitacora a = AjustesBitacora.actuales();
            return new Dia(f, filas(filas, f), activas,
                    new Ajustes(a.rutaManual, a.carpetaSalida, a.carpetaExportes, a.pausaSegundos),
                    new Estado(a.ultimoEmparejado, a.pendienteEscribir, a.ultimoError));
        });
    }

    /** Filas de hoy de una operación (pantalla de Cargue). */
    public List<VistaFila> filasHoy(long operacionId) {
        LocalDate hoy = hoy();
        return QuarkusTransaction.requiringNew().call(() -> filas(FilaBitacora.delDia(hoy, operacionId), hoy));
    }

    private static List<VistaFila> filas(List<FilaBitacora> filas, LocalDate dia) {
        return filas.stream().map(x -> VistaFila.de(x, ObservacionCampana.texto(dia, x.campanaId))).toList();
    }

    public void observacion(long campanaId, String texto) {
        String t = texto == null ? "" : texto.trim();
        if (t.length() > 1000) {
            throw new ValidacionException("La observación admite hasta 1000 caracteres.");
        }
        LocalDate hoy = hoy();
        QuarkusTransaction.requiringNew().run(() -> {
            Campana c = Campana.findById(campanaId);
            if (c == null) {
                throw new NoEncontradoException("La campaña ya no está registrada.");
            }
            ObservacionCampana o = ObservacionCampana.de(hoy, campanaId).orElse(null);
            if (o == null) {
                o = new ObservacionCampana();
                o.fecha = hoy;
                o.campanaId = campanaId;
                o.texto = t;
                o.persist();
            } else {
                o.texto = t;
            }
        });
        auditoria.registrar("observacion-bitacora", "campana=" + campanaId + " caracteres=" + t.length());
        cambios.fire(new CambioBitacora());
    }

    /** Ids de las campañas activas hoy (para "cerrar todas"). */
    public List<Long> activasHoy() {
        LocalDate hoy = hoy();
        return QuarkusTransaction.requiringNew().call(() ->
                Campana.<Campana>list("activaDia", hoy).stream().map(c -> c.id).toList());
    }

    public long operacionDe(long campanaId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = Campana.findById(campanaId);
            if (c == null) {
                throw new NoEncontradoException("La campaña ya no está registrada.");
            }
            return c.operacionId;
        });
    }

    public Ajustes ajustes() {
        return QuarkusTransaction.requiringNew().call(() -> {
            AjustesBitacora a = AjustesBitacora.actuales();
            return new Ajustes(a.rutaManual, a.carpetaSalida, a.carpetaExportes, a.pausaSegundos);
        });
    }

    public Ajustes guardarAjustes(Ajustes nuevos) {
        if (nuevos == null) {
            throw new ValidacionException("Faltan los ajustes.");
        }
        List<String> errores = new ArrayList<>();
        String manual = limpio(nuevos.rutaManual());
        String salida = limpio(nuevos.carpetaSalida());
        String exportes = limpio(nuevos.carpetaExportes());
        int pausa = nuevos.pausaSegundos() == null ? AjustesBitacora.PAUSA_POR_DEFECTO : nuevos.pausaSegundos();
        if (manual != null && (!Files.isRegularFile(Path.of(manual)) || !manual.toLowerCase(Locale.ROOT).endsWith(".xlsx"))) {
            errores.add("La bitácora manual debe ser un archivo .xlsx que exista en este computador.");
        }
        if (salida != null && !Files.isDirectory(Path.of(salida))) {
            errores.add("La carpeta de salida no existe en este computador.");
        }
        if (exportes != null && !Files.isDirectory(Path.of(exportes))) {
            errores.add("La carpeta de exportes no existe en este computador.");
        }
        if (pausa < PAUSA_MINIMA || pausa > PAUSA_MAXIMA) {
            errores.add("La pausa entre envíos debe estar entre " + PAUSA_MINIMA + " y " + PAUSA_MAXIMA + " segundos.");
        }
        if (salida != null && manual != null && Path.of(manual).getParent() != null
                && Path.of(manual).getFileName().toString().equalsIgnoreCase(EscritorBitacora.ARCHIVO_APP)) {
            errores.add("La bitácora manual no puede ser el archivo que escribe la app.");
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        QuarkusTransaction.requiringNew().run(() -> {
            AjustesBitacora a = AjustesBitacora.actuales();
            a.rutaManual = manual;
            a.carpetaSalida = salida;
            a.carpetaExportes = exportes;
            a.pausaSegundos = pausa;
        });
        auditoria.registrar("ajustes-bitacora", "pausa=" + pausa + " manual=" + (manual != null) + " salida=" + (salida != null)
                + " exportes=" + (exportes != null));
        cambios.fire(new CambioBitacora());
        return ajustes();
    }

    private static String limpio(String s) {
        String t = s == null ? "" : s.trim();
        return t.isEmpty() ? null : Textos.recortar(t, 1000);
    }
}
