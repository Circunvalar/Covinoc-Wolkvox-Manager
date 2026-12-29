package com.covinoc.wolkvox.operacion;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.ResultadoReporte;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.persistencia.AsignacionPlanta;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.ExporteCampana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.persistencia.PerfilAlertas;
import com.covinoc.wolkvox.persistencia.Regla;
import com.covinoc.wolkvox.persistencia.Reporte;
import com.covinoc.wolkvox.persistencia.SkillOperacion;
import com.covinoc.wolkvox.planta.ColumnasPlanta;
import com.covinoc.wolkvox.planta.OrigenPlanta;
import com.covinoc.wolkvox.programador.ProgramadorReportes;
import com.covinoc.wolkvox.programador.Turnos;
import com.covinoc.wolkvox.reglas.FormatoReglas;
import com.covinoc.wolkvox.reglas.FormatoReglas.FilaRegla;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta;
import com.covinoc.wolkvox.tarjeta.ServicioTarjeta;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

/** Crear, editar, borrar y consultar operaciones. Toda la validación de datos está aquí. */
@ApplicationScoped
public class ServicioOperaciones {


    @Inject
    com.covinoc.wolkvox.planta.PlantaBaseDatos plantaBaseDatos;

    @Inject
    CifradoSecretos cifrado;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    ServicioTarjeta tarjetas;

    @Inject
    ProgramadorReportes programador;

    @Inject
    ConectorWolkvox wolkvox;

    @Inject
    Event<OperacionCambiada> cambios;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    @Transactional
    public List<VistaOperacion> listar() {
        List<Operacion> operaciones = Operacion.list("order by nombre");
        return operaciones.stream().map(this::vista).toList();
    }

    @Transactional
    public VistaOperacion obtener(long id) {
        return vista(buscar(id));
    }

    @Transactional
    public VistaOperacion crear(DatosOperacion d) {
        if (d == null) {
            throw new ValidacionException("Faltan los datos de la operación.");
        }
        List<String> errores = new ArrayList<>();
        Operacion op = new Operacion();
        aplicar(op, d, true, errores);
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        LocalDateTime ahora = LocalDateTime.now(reloj);
        op.plantillaTarjeta = tarjetas.aJson(PlantillaTarjeta.porDefecto());
        ColumnasPlanta col = ColumnasPlanta.POR_DEFECTO;
        op.plantaColId = col.idAgente();
        op.plantaColNombre = col.nombreAgente();
        op.plantaColCoordinador = col.coordinador();
        op.plantaColCorreo = col.correoCoordinador();
        op.plantaColSkills = col.skills();
        // La planta sale de la tabla de su división si la base analítica está configurada
        op.plantaOrigen = plantaBaseDatos.estado().configurada() ? OrigenPlanta.BASE_DATOS : OrigenPlanta.ARCHIVO;
        op.creadaEn = ahora;
        op.actualizadaEn = ahora;
        op.actualizadaPor = auditoria.usuario();
        op.persist();
        crearReglas(op.id, TipoRegla.ESTADO, FormatoReglas.ESTADOS_POR_DEFECTO);
        crearReglas(op.id, TipoRegla.METRICA, FormatoReglas.METRICAS_POR_DEFECTO);
        auditoria.registrar("crear-operacion", "operacion=" + op.id + " (" + op.nombre + ") division=" + op.division + " vehiculo=" + op.vehiculo
                + " servidor=" + op.servidorWolkvox);
        cambios.fire(new OperacionCambiada(op.id));
        return vista(op);
    }

    @Transactional
    public VistaOperacion actualizar(long id, DatosOperacion d) {
        Operacion op = buscar(id);
        if (d == null) {
            throw new ValidacionException("Faltan los datos de la operación.");
        }
        if (d.version() != null && d.version() != op.version) {
            throw new ValidacionException("Alguien más cambió esta operación mientras la editabas. Recarga la página.");
        }
        List<String> errores = new ArrayList<>();
        boolean cambiaToken = d.token() != null && !d.token().isBlank();
        boolean cambiaWebhook = Boolean.TRUE.equals(d.quitarWebhook()) || (d.webhookTeams() != null && !d.webhookTeams().isBlank());
        aplicar(op, d, false, errores);
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        op.actualizadaEn = LocalDateTime.now(reloj);
        op.actualizadaPor = auditoria.usuario();
        auditoria.registrar("editar-operacion", "operacion=" + op.id + " (" + op.nombre + ")"
                + (cambiaToken ? " cambió el token" : "") + (cambiaWebhook ? " cambió el enlace de Teams" : ""));
        cambios.fire(new OperacionCambiada(op.id));
        return vista(op);
    }

    @Transactional
    public void eliminar(long id) {
        Operacion op = buscar(id);
        String nombre = op.nombre;
        op.delete();
        auditoria.registrar("eliminar-operacion", "operacion=" + id + " (" + nombre + ")");
        cambios.fire(new OperacionCambiada(id));
    }

    @Transactional
    public VistaOperacion cambiarActiva(long id, boolean activa) {
        Operacion op = buscar(id);
        op.activa = activa;
        op.actualizadaEn = LocalDateTime.now(reloj);
        op.actualizadaPor = auditoria.usuario();
        auditoria.registrar(activa ? "activar-operacion" : "desactivar-operacion", "operacion=" + op.id + " (" + op.nombre + ")");
        cambios.fire(new OperacionCambiada(op.id));
        return vista(op);
    }

    /** Prueba con datos del formulario (operación nueva). */
    public ResultadoConexion probarConexion(String servidor, String token) {
        if (token == null || token.isBlank()) {
            throw new ValidacionException("Escribe el token de Wolkvox para probar la conexión.");
        }
        return probar(destinos.validarServidor(servidor), token.trim());
    }

    /** Prueba con los datos guardados de una operación (o con un token nuevo si se escribió). */
    public ResultadoConexion probarConexion(long id, String servidor, String token) {
        Operacion op = QuarkusTransaction.requiringNew().call(() -> buscar(id));
        String s = servidor == null || servidor.isBlank() ? op.servidorWolkvox : destinos.validarServidor(servidor);
        String t = token == null || token.isBlank() ? cifrado.descifrar(op.tokenCifrado) : token.trim();
        return probar(s, t);
    }

    private ResultadoConexion probar(String servidor, String token) {
        try {
            List<Agente> agentes = wolkvox.obtenerAgentes(servidor, token);
            List<String> estados = new ArrayList<>(new TreeSet<>(agentes.stream().map(Agente::estado)
                    .filter(e -> !e.isBlank()).toList()));
            return new ResultadoConexion(true, agentes.size(), estados,
                    "Conexión correcta: Wolkvox devolvió " + agentes.size() + " agente(s) conectados.");
        } catch (FuenteDatosException e) {
            return new ResultadoConexion(false, 0, List.of(), e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ResultadoConexion(false, 0, List.of(), "La prueba se interrumpió.");
        }
    }

    static Operacion buscar(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + id + ".");
        }
        return op;
    }

    // =====================================================================
    // Validación y aplicación de datos
    // =====================================================================

    private void aplicar(Operacion op, DatosOperacion d, boolean nueva, List<String> errores) {
        String nombre = d.nombre() == null ? "" : d.nombre().trim().replaceAll("\\s+", " ");
        if (nombre.length() < 2 || nombre.length() > 100) {
            errores.add("El nombre de la operación debe tener entre 2 y 100 caracteres.");
        } else {
            String normalizado = Textos.normalizar(nombre);
            long repetidas = op.id == null
                    ? Operacion.count("nombreNormalizado", normalizado)
                    : Operacion.count("nombreNormalizado = ?1 and id <> ?2", normalizado, op.id);
            if (repetidas > 0) {
                errores.add("Ya existe una operación llamada \"" + nombre + "\".");
            }
            op.nombre = nombre;
            op.nombreNormalizado = normalizado;
        }

        if (d.division() != null && !d.division().isBlank()) {
            Division.leer(d.division()).ifPresentOrElse(div -> op.division = div,
                    () -> errores.add("La división debe ser ASSET, ACTIVITY o SEP."));
        } else if (nueva) {
            errores.add("Elige la división de la campaña (ASSET, ACTIVITY o SEP).");
        }
        String vehiculo = limpiar(d.vehiculo(), 200);
        if (vehiculo != null) {
            op.vehiculo = vehiculo;
        } else if (nueva) {
            errores.add("Elige el vehículo de la campaña (el valor de VEHICULO en la tabla de su división).");
        }

        try {
            op.servidorWolkvox = destinos.validarServidor(d.servidorWolkvox());
        } catch (ValidacionException e) {
            errores.addAll(e.errores());
        }

        String token = d.token() == null ? "" : d.token().trim();
        if (!token.isEmpty()) {
            if (token.length() > 1000 || token.matches(".*\\s.*")) {
                errores.add("El token de Wolkvox no es válido (no debe tener espacios).");
            } else {
                op.tokenCifrado = cifrado.cifrar(token);
            }
        } else if (nueva) {
            errores.add("Escribe el token de la API de Wolkvox de esta operación.");
        }

        String webhook = d.webhookTeams() == null ? "" : d.webhookTeams().trim();
        if (Boolean.TRUE.equals(d.quitarWebhook())) {
            op.webhookCifrado = null;
        } else if (!webhook.isEmpty()) {
            try {
                op.webhookCifrado = cifrado.cifrar(destinos.validarWebhook(webhook).toString());
            } catch (ValidacionException e) {
                errores.addAll(e.errores());
            }
        }

        int periodicidad = d.periodicidadMinutos() == null ? 15 : d.periodicidadMinutos();
        String errorPeriodicidad = Turnos.errorPeriodicidad(periodicidad);
        if (errorPeriodicidad != null) {
            errores.add(errorPeriodicidad);
        }
        op.periodicidadMinutos = periodicidad;
        op.activa = d.activa() == null ? (nueva ? false : op.activa) : d.activa();
        boolean enviarTeams = d.enviarTeams() == null ? (nueva || op.enviarTeams) : d.enviarTeams();
        if (!nueva && enviarTeams != op.enviarTeams) {
            op.perfilActivo = null; // ya no es la configuración del perfil
        }
        op.enviarTeams = enviarTeams;
        op.incluirTodosAgentes = d.incluirTodosLosAgentes() == null ? (nueva || op.incluirTodosAgentes) : d.incluirTodosLosAgentes();

        String coordNombre = limpiar(d.coordinadorDefectoNombre(), 150);
        String coordCorreo = limpiar(d.coordinadorDefectoCorreo(), 200);
        if (coordCorreo != null && !coordCorreo.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            errores.add("El correo del coordinador por defecto no es válido.");
        }
        if (coordNombre != null && coordCorreo == null) {
            errores.add("Escribe el correo del coordinador por defecto (sin correo no se le puede etiquetar).");
        }
        op.coordinadorDefectoNombre = coordNombre;
        op.coordinadorDefectoCorreo = coordCorreo;
    }

    private static String limpiar(String valor, int max) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        String v = valor.trim();
        return v.length() > max ? v.substring(0, max) : v;
    }

    private static void crearReglas(long operacionId, TipoRegla tipo, List<FilaRegla> filas) {
        int orden = 0;
        for (FilaRegla f : filas) {
            Regla r = new Regla();
            r.operacionId = operacionId;
            r.tipo = tipo;
            r.nombre = f.nombre();
            r.nombreNormalizado = Textos.normalizar(f.nombre());
            r.limiteSegundos = f.segundos();
            r.activa = f.activa();
            r.notas = f.notas();
            r.orden = orden++;
            r.persist();
        }
    }

    // =====================================================================
    // Vista
    // =====================================================================

    private VistaOperacion vista(Operacion op) {
        return new VistaOperacion(
                op.id,
                op.nombre,
                op.division,
                op.vehiculo,
                op.activa,
                op.periodicidadMinutos,
                op.servidorWolkvox,
                ocultarToken(op),
                op.webhookCifrado != null,
                ocultarWebhook(op),
                op.enviarTeams,
                op.incluirTodosAgentes,
                op.coordinadorDefectoNombre,
                op.coordinadorDefectoCorreo,
                op.activa ? programador.proximo(op.id).orElse(null) : null,
                ultimoReporte(op.id),
                Regla.count("operacionId = ?1 and activa = true", op.id),
                AsignacionPlanta.count("operacionId", op.id),
                op.plantaCargadoEn,
                op.plantaOrigen == null ? OrigenPlanta.ARCHIVO : op.plantaOrigen,
                SkillOperacion.seleccionadas(op.id),
                op.perfilActivo == null ? null : Optional.ofNullable(PerfilAlertas.buscar(op.id, op.perfilActivo))
                        .map(p -> p.nombre).orElse(null),
                campanas(op.id),
                FilaBitacora.count("operacionId = ?1 and fecha = ?2", op.id, LocalDate.now(reloj)),
                op.actualizadaEn,
                op.actualizadaPor,
                op.version);
    }

    private String ocultarToken(Operacion op) {
        try {
            return Textos.enmascarar(cifrado.descifrar(op.tokenCifrado));
        } catch (IllegalStateException e) {
            return "(no se puede leer: vuelve a escribirlo)";
        }
    }

    private String ocultarWebhook(Operacion op) {
        if (op.webhookCifrado == null) {
            return null;
        }
        try {
            return URI.create(cifrado.descifrar(op.webhookCifrado)).getHost();
        } catch (RuntimeException e) {
            return "(no se puede leer: vuelve a escribirlo)";
        }
    }

    private VistaOperacion.Campanas campanas(long operacionId) {
        List<Campana> registradas = Campana.deOperacion(operacionId);
        Map<Long, ExporteCampana> ultimos = new HashMap<>();
        for (ExporteCampana e : ExporteCampana.desde(operacionId, LocalDate.now(reloj).atStartOfDay())) {
            if (e.campanaId != null) {
                ultimos.putIfAbsent(e.campanaId, e);
            }
        }
        int exportadas = (int) registradas.stream()
                .map(c -> ultimos.get(c.id))
                .filter(e -> e != null && e.resultado != ExporteCampana.Resultado.ERROR)
                .count();
        return new VistaOperacion.Campanas(registradas.size(), exportadas);
    }

    private static VistaOperacion.UltimoReporte ultimoReporte(long operacionId) {
        List<Object[]> filas = Reporte.getEntityManager().createQuery(
                        "select r.id, r.estado, r.inicio, r.alertas, r.motivoError from Reporte r "
                                + "where r.operacionId = ?1 order by r.inicio desc", Object[].class)
                .setParameter(1, operacionId)
                .setMaxResults(1)
                .getResultList();
        if (filas.isEmpty()) {
            return null;
        }
        Object[] f = filas.get(0);
        return new VistaOperacion.UltimoReporte((Long) f[0], (ResultadoReporte.Estado) f[1],
                (LocalDateTime) f[2], (Integer) f[3], (String) f[4]);
    }
}
