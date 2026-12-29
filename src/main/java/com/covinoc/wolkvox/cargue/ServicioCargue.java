package com.covinoc.wolkvox.cargue;

import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.campanas.TipoCampana;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/** Bases de la carpeta de cada operación: listar y validar, y cargarlas (crea la fila de la bitácora y encola). */
@ApplicationScoped
public class ServicioCargue {

    @Inject
    MotorCargue motor;

    @Inject
    ConexionOperacion conexiones;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    /** true mientras la operación tiene bases en cola o cargando. */
    public boolean ocupada(long operacionId) {
        return motor.ocupada(operacionId);
    }

    public String carpeta(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> operacion(operacionId).carpetaBases);
    }

    public void guardarCarpeta(long operacionId, String carpeta) {
        String ruta = carpeta == null ? "" : carpeta.trim();
        if (ruta.isEmpty() || !Files.isDirectory(Path.of(ruta))) {
            throw new ValidacionException("La carpeta no existe en este computador: " + Textos.recortar(ruta, 300));
        }
        QuarkusTransaction.joiningExisting().run(() -> operacion(operacionId).carpetaBases = ruta);
        auditoria.registrar("cargue-carpeta", "operacion=" + operacionId);
    }

    /** Los .csv de la carpeta (solo el primer nivel), validados con el formato que indique su encabezado. */
    public List<VistaBase> bases(long operacionId) {
        Path carpeta = carpetaExistente(operacionId);
        List<VistaBase> vistas = new ArrayList<>();
        for (Path csv : archivos(carpeta)) {
            try {
                BaseLeida b = validar(csv);
                vistas.add(new VistaBase(b.archivo(), b.formato().name(), b.registros(), ValidadorBase.bloques(b.registros()),
                        b.cargable(), b.motivos(), b.troncal().texto()));
            } catch (IOException e) {
                vistas.add(new VistaBase(csv.getFileName().toString(), "", 0, 0, false,
                        List.of("No se pudo leer el archivo: " + e.getMessage()), ""));
            }
        }
        return vistas;
    }

    /** Valida con el formato predictivo; si el encabezado es el de preview, con ese. */
    static BaseLeida validar(Path csv) throws IOException {
        BaseLeida pds = ValidadorBase.validar(csv, FormatoBase.PREDICTIVA);
        if (pds.problemas().stream().noneMatch(p -> p.linea() == 1)) {
            return pds;
        }
        BaseLeida preview = ValidadorBase.validar(csv, FormatoBase.PREVIEW);
        return preview.problemas().stream().noneMatch(p -> p.linea() == 1) ? preview : pds;
    }

    /** Valida todo, crea o une las filas del día y encola. Devuelve los ids de las filas. */
    public List<Long> cargar(long operacionId, List<SolicitudCargue> solicitudes) {
        if (solicitudes == null || solicitudes.isEmpty()) {
            throw new ValidacionException("Selecciona al menos una base para cargar.");
        }
        Path carpeta = carpetaExistente(operacionId);
        List<Path> disponibles = archivos(carpeta);
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        record Preparada(SolicitudCargue s, Path csv, BaseLeida base, Campana campana) {
        }
        List<Preparada> preparadas = new ArrayList<>();
        List<String> errores = new ArrayList<>();
        for (SolicitudCargue s : solicitudes) {
            Path csv = disponibles.stream().filter(p -> p.getFileName().toString().equals(s.archivo())).findFirst().orElse(null);
            if (csv == null) {
                errores.add(s.archivo() + ": no está en la carpeta de bases.");
                continue;
            }
            Campana c = QuarkusTransaction.joiningExisting().call(() -> Campana.<Campana>findById(s.campanaId()));
            if (c == null || c.operacionId != operacionId) {
                errores.add(s.archivo() + ": la campaña no es de esta operación.");
                continue;
            }
            String horario = horario(s.horaInicio(), s.horaFinal());
            if (horario != null) {
                errores.add(s.archivo() + ": " + horario);
                continue;
            }
            BaseLeida b;
            try {
                b = validar(csv);
            } catch (IOException e) {
                errores.add(s.archivo() + ": no se pudo leer (" + e.getMessage() + ").");
                continue;
            }
            if (!b.cargable()) {
                errores.add(s.archivo() + ": " + String.join(" ", b.motivos()));
                continue;
            }
            FormatoBase esperado = FormatoBase.de(TipoCampana.desde(c.tipoWolkvox));
            if (b.formato() != esperado) {
                errores.add(s.archivo() + ": la base tiene el encabezado de " + b.formato().name().toLowerCase(Locale.ROOT)
                        + " y la campaña " + c.campaignId + " es " + esperado.name().toLowerCase(Locale.ROOT) + ".");
                continue;
            }
            preparadas.add(new Preparada(s, csv, b, c));
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        String usuario = auditoria.usuario();
        LocalDate hoy = LocalDate.now(reloj);
        List<Long> ids = new ArrayList<>();
        for (Preparada p : preparadas) {
            long filaId = QuarkusTransaction.requiringNew().call(() -> fila(hoy, operacionId, p.campana().id, p.s(), p.base(), usuario));
            ids.add(filaId);
            auditoria.registrar("cargue", "operacion=" + operacionId + " campana=" + p.campana().campaignId + " archivo="
                    + p.base().archivo() + " registros=" + p.base().registros());
            motor.encolar(op, filaId, p.campana().campaignId, p.csv(), p.base().formato());
        }
        return ids;
    }

    private FilaBitacora crearOUnir(LocalDate hoy, long operacionId, Campana c, SolicitudCargue s, BaseLeida b, String usuario) {
        String lista = b.archivo().replaceFirst("(?i)\\.csv$", "");
        FilaBitacora f = FilaBitacora.buscar(hoy, c.id).orElse(null);
        if (f == null) {
            f = new FilaBitacora();
            f.fecha = hoy;
            f.operacionId = operacionId;
            f.campanaId = c.id;
            f.campaignId = c.campaignId;
            f.nombreCampana = c.nombre;
            f.nombreLista = lista;
            f.horaInicio = s.horaInicio();
            f.horaFinal = s.horaFinal();
            f.estrategiaMarcacion = estrategia(c, lista);
            f.troncal = b.troncal().texto();
            f.usuario = usuario;
            f.creadaEn = LocalDateTime.now(reloj);
            f.estadoCargue = FilaBitacora.Estado.EN_COLA;
            f.persist();
        } else {
            // Wolkvox une las bases de la misma campaña: una sola fila
            f.nombreLista = Textos.recortar(f.nombreLista + " + " + lista, 1000);
            f.horaInicio = s.horaInicio().compareTo(f.horaInicio) < 0 ? s.horaInicio() : f.horaInicio;
            f.horaFinal = s.horaFinal().compareTo(f.horaFinal) > 0 ? s.horaFinal() : f.horaFinal;
            if (f.troncal == null || f.troncal.isEmpty()) {
                f.troncal = b.troncal().texto();
            } else if (!List.of(f.troncal.split(" / ")).contains(b.troncal().texto())) {
                f.troncal = f.troncal + " / " + b.troncal().texto();
            }
            if (f.estrategiaMarcacion != null && !"BLASTER".equals(f.estrategiaMarcacion) && "BLASTER".equals(estrategia(c, lista))) {
                f.estrategiaMarcacion = "BLASTER";
            }
        }
        f.bloquesTotal += ValidadorBase.bloques(b.registros());
        if (f.estadoCargue != FilaBitacora.Estado.ERROR && f.estadoCargue != FilaBitacora.Estado.REVISAR) {
            f.mensaje = null; // un problema anterior se conserva para avisarlo al terminar
        }
        f.estadoCargue = FilaBitacora.Estado.EN_COLA;
        c = Campana.findById(c.id);
        c.activaDia = hoy;
        return f;
    }

    private long fila(LocalDate hoy, long operacionId, long campanaId, SolicitudCargue s, BaseLeida b, String usuario) {
        Campana c = Campana.findById(campanaId);
        FilaBitacora f = crearOUnir(hoy, operacionId, c, s, b, usuario);
        return f.id;
    }

    /** PREVIEW si la campaña es preview; BLASTER si la lista lo dice; si no, el tipo configurado. */
    static String estrategia(Campana c, String lista) {
        if (TipoCampana.desde(c.tipoWolkvox) == TipoCampana.PREVIEW) {
            return "PREVIEW";
        }
        if (lista.toUpperCase(Locale.ROOT).contains("BLASTER")) {
            return "BLASTER";
        }
        return c.tipoMarcacion == null || c.tipoMarcacion.isBlank() ? "PREDICTIVA" : c.tipoMarcacion;
    }

    /** null si el horario está bien; si no, el problema. */
    static String horario(String inicio, String fin) {
        try {
            LocalTime i = LocalTime.parse(inicio);
            LocalTime f = LocalTime.parse(fin);
            if (inicio.length() != 5 || fin.length() != 5) {
                return "las horas van como HH:mm.";
            }
            return f.isAfter(i) ? null : "la hora final debe ser posterior a la de inicio.";
        } catch (RuntimeException e) {
            return "las horas van como HH:mm.";
        }
    }

    private Path carpetaExistente(long operacionId) {
        String ruta = carpeta(operacionId);
        if (ruta == null || ruta.isBlank()) {
            throw new ValidacionException("Esta operación no tiene carpeta de bases. Escógela primero.");
        }
        Path p = Path.of(ruta);
        if (!Files.isDirectory(p)) {
            throw new ValidacionException("La carpeta de bases ya no existe en este computador: " + Textos.recortar(ruta, 300));
        }
        return p;
    }

    private static List<Path> archivos(Path carpeta) {
        try (Stream<Path> s = Files.list(carpeta)) {
            return s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Operacion operacion(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("La operación ya no existe.");
        }
        return op;
    }
}
