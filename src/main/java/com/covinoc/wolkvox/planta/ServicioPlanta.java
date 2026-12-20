package com.covinoc.wolkvox.planta;

import com.covinoc.wolkvox.coordinadores.ArchivoCoordinadores;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.error.ArchivoExcelException;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.PlantaException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.AsignacionPlanta;
import com.covinoc.wolkvox.operacion.Division;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Planta activa de la campaña (agente → coordinador y skills) de cada operación.
 * <p>
 * Lo normal es {@link OrigenPlanta#BASE_DATOS}: en cada reporte se lee la tabla de la división de
 * la campaña en la base analítica (solo lectura), filtrada por su vehículo. La extensión de Wolkvox
 * sale de la tabla (ASSET) o del cruce por documento con la API de Wolkvox (ACTIVITY y SEP), y el
 * correo del coordinador del Excel de coordinadores. Como respaldo se puede subir un Excel
 * ({@link OrigenPlanta#ARCHIVO}).
 */
@ApplicationScoped
public class ServicioPlanta {

    private static final int FILAS_MUESTRA = 100;

    @Inject
    Clock reloj;

    @Inject
    Auditoria auditoria;

    @Inject
    PlantaBaseDatos baseDatos;

    @Inject
    CruceDocumentosWolkvox cruce;

    @Inject
    ArchivoCoordinadores coordinadores;

    @Inject
    CifradoSecretos cifrado;

    /** Planta leída de la base analítica, con lo que no se pudo cruzar. */
    record LecturaBase(List<Asignacion> asignaciones, List<String> advertencias, int personas) {
    }

    public record FilaPlanta(String idAgente, String nombreAgente, String coordinador, String correoCoordinador,
                             String skills) {
    }

    /**
     * @param origen            de dónde sale la planta activa de esta operación
     * @param baseDatos         si la conexión a Postgres está configurada en el .env
     * @param agentesConSkills  agentes del archivo que traen al menos una skill
     */
    public record EstadoPlanta(OrigenPlanta origen, PlantaBaseDatos.Estado baseDatos, String archivo,
                               LocalDateTime cargadoEn, long agentes, long coordinadores, long agentesConSkills,
                               List<String> advertencias, ColumnasPlanta columnas, String hoja,
                               List<FilaPlanta> muestra) {
    }

    /** Resultado de probar la lectura desde la base de datos. */
    public record PruebaBaseDatos(boolean exito, String mensaje, int agentes, List<FilaPlanta> muestra) {
    }

    @Transactional
    public EstadoPlanta obtener(long operacionId) {
        Operacion op = operacion(operacionId);
        List<AsignacionPlanta> filas = AsignacionPlanta.deOperacion(operacionId);
        PlantaActiva planta = new PlantaActiva(filas.stream().map(ServicioPlanta::aDominio).toList(), List.of());
        List<String> advertencias = op.plantaAdvertencias == null || op.plantaAdvertencias.isBlank()
                ? List.of() : List.of(op.plantaAdvertencias.split("\n"));
        List<FilaPlanta> muestra = filas.stream().limit(FILAS_MUESTRA)
                .map(a -> new FilaPlanta(a.idAgente, a.nombreAgente, a.coordinadorNombre, a.coordinadorCorreo,
                        a.skills == null ? "" : a.skills))
                .toList();
        long conSkills = filas.stream().filter(a -> !Textos.vacio(a.skills)).count();
        return new EstadoPlanta(origen(op), baseDatos.estado(), op.plantaArchivo, op.plantaCargadoEn, filas.size(),
                planta.coordinadores(), conSkills, advertencias, columnas(op), op.plantaHoja, muestra);
    }

    /**
     * Carga una planta activa nueva y reemplaza la anterior. Si el archivo no trae ningún agente con
     * coordinador, no se toca la planta actual.
     */
    @Transactional
    public EstadoPlanta importar(long operacionId, String nombreArchivo, byte[] contenido,
                                 ColumnasPlanta columnas, String hoja) throws PlantaException {
        Operacion op = operacion(operacionId);
        ColumnasPlanta col = validarColumnas(columnas);
        Optional<String> hojaElegida = Optional.ofNullable(hoja).map(String::trim).filter(h -> !h.isEmpty());
        String nombre = nombreSeguro(nombreArchivo);

        FormatoPlanta.LecturaPlanta lectura = FormatoPlanta.leer(contenido, nombre, col, hojaElegida);
        if (lectura.asignaciones().isEmpty()) {
            List<String> errores = new ArrayList<>(List.of("El archivo no tiene agentes con coordinador; no se cambió la planta activa actual."));
            errores.addAll(lectura.advertencias());
            throw new ValidacionException(errores);
        }

        AsignacionPlanta.delete("operacionId", operacionId);
        AsignacionPlanta.flush();
        for (Asignacion a : lectura.asignaciones()) {
            AsignacionPlanta e = new AsignacionPlanta();
            e.operacionId = operacionId;
            e.idAgente = recortar(a.idAgente(), 50);
            e.nombreAgente = recortar(a.nombreAgente(), 200);
            e.coordinadorNombre = recortar(a.coordinador().nombre(), 200);
            e.coordinadorCorreo = a.coordinador().tieneCorreo() ? recortar(a.coordinador().correo(), 200) : null;
            e.skills = a.skills().isEmpty() ? null : recortar(String.join(", ", a.skills()), 2000);
            e.persist();
        }
        op.plantaArchivo = nombre;
        op.plantaCargadoEn = LocalDateTime.now(reloj);
        op.plantaAdvertencias = recortar(String.join("\n", lectura.advertencias()), 10_000);
        op.plantaColId = col.idAgente();
        op.plantaColNombre = col.nombreAgente();
        op.plantaColCoordinador = col.coordinador();
        op.plantaColCorreo = col.correoCoordinador();
        op.plantaColSkills = col.skills();
        op.plantaHoja = hojaElegida.orElse(null);
        op.actualizadaPor = auditoria.usuario();
        auditoria.registrar("subir-planta", "operacion=" + op.id + " (" + op.nombre + ") archivo=" + nombre
                + " agentes=" + lectura.asignaciones().size());
        return obtener(operacionId);
    }

    /** Cambia de dónde se toma la planta activa (archivo o base de datos). */
    @Transactional
    public EstadoPlanta cambiarOrigen(long operacionId, OrigenPlanta origen) {
        if (origen == null) {
            throw new ValidacionException("Elige de dónde se toma la planta activa: archivo o base de datos.");
        }
        Operacion op = operacion(operacionId);
        if (origen == OrigenPlanta.BASE_DATOS && !baseDatos.estado().configurada()) {
            throw new ValidacionException("La base de datos todavía no está configurada. Falta en el .env: "
                    + String.join(", ", baseDatos.estado().faltantes()) + ".");
        }
        if (origen(op) != origen) {
            op.plantaOrigen = origen;
            op.actualizadaPor = auditoria.usuario();
            auditoria.registrar("origen-planta", "operacion=" + op.id + " (" + op.nombre + ") origen=" + origen);
        }
        return obtener(operacionId);
    }

    /** Lee la planta de la base de datos sin guardar nada, para revisar la configuración. */
    public PruebaBaseDatos probarBaseDatos(long operacionId) {
        Operacion op = QuarkusTransaction.requiringNew().call(() -> operacion(operacionId));
        try {
            LecturaBase lectura = leerDeBase(op, true);
            List<Asignacion> filas = lectura.asignaciones();
            List<FilaPlanta> muestra = filas.stream().limit(50)
                    .map(a -> new FilaPlanta(a.idAgente(), a.nombreAgente(), a.coordinador().nombre(),
                            a.coordinador().correo(), String.join(", ", a.skills())))
                    .toList();
            String donde = op.division + " / " + op.vehiculo;
            String mensaje = lectura.personas() == 0
                    ? "La base respondió, pero no hay personas activas en " + donde + "."
                    : "Conexión correcta: " + lectura.personas() + " persona(s) activas en " + donde + ", "
                    + filas.size() + " con extensión de Wolkvox.";
            List<String> avisos = new ArrayList<>(List.of(mensaje));
            avisos.addAll(lectura.advertencias());
            return new PruebaBaseDatos(!filas.isEmpty(), String.join(" ", avisos), filas.size(), muestra);
        } catch (PlantaException | FuenteDatosException e) {
            return new PruebaBaseDatos(false, e.getMessage(), 0, List.of());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new PruebaBaseDatos(false, "La consulta se interrumpió.", 0, List.of());
        }
    }

    /**
     * Lee la planta de la división y el vehículo de la operación. Las personas sin extensión de
     * Wolkvox (documento que no aparece en Wolkvox) quedan fuera y se cuentan en las advertencias.
     */
    LecturaBase leerDeBase(Operacion op, boolean forzarCruce)
            throws PlantaException, FuenteDatosException, InterruptedException {
        if (op.division == null) {
            throw new PlantaException("La campaña no tiene división: elígela en la pestaña General.");
        }
        if (Textos.vacio(op.vehiculo)) {
            throw new PlantaException("La campaña no tiene vehículo: elígelo en la pestaña General.");
        }
        Division division = op.division;
        List<PersonaBase> personas = baseDatos.personal(division, op.vehiculo);
        Map<String, String> porDocumento = Map.of();
        if (division.cruzaPorDocumento() && !personas.isEmpty()) {
            if (!cruce.configurado()) {
                throw new FuenteDatosException("Para " + division + " hay que cruzar el documento con Wolkvox: falta "
                        + "configurar ALERTAS_WOLKVOX_URL_INFO_AGENTES en el .env.");
            }
            porDocumento = cruce.cruce(op.servidorWolkvox, cifrado.descifrar(op.tokenCifrado), forzarCruce).porDocumento();
        }
        List<Asignacion> asignaciones = new ArrayList<>();
        List<String> sinExtension = new ArrayList<>();
        Set<String> sinCorreo = new LinkedHashSet<>();
        for (PersonaBase p : personas) {
            String id = division.cruzaPorDocumento()
                    ? porDocumento.getOrDefault(CruceDocumentosWolkvox.normalizarDocumento(p.documento()), "")
                    : p.extension();
            if (id.isEmpty()) {
                sinExtension.add(p.nombre().isEmpty() ? "doc. " + p.documento() : p.nombre());
                continue;
            }
            String correo = coordinadores.correo(p.coordinador()).orElse("");
            if (correo.isEmpty() && !p.coordinador().isEmpty()) {
                sinCorreo.add(p.coordinador());
            }
            asignaciones.add(new Asignacion(id, p.nombre(), new Contacto(p.coordinador(), correo)));
        }
        List<String> advertencias = new ArrayList<>();
        if (!sinExtension.isEmpty()) {
            advertencias.add(sinExtension.size() + " persona(s) de la base no tienen extensión de Wolkvox"
                    + (division.cruzaPorDocumento() ? " (su documento no aparece en Wolkvox)" : "") + ": "
                    + resumir(sinExtension) + ".");
        }
        if (!sinCorreo.isEmpty()) {
            advertencias.add(sinCorreo.size() + " coordinador(es) sin correo (no se les puede etiquetar en Teams): "
                    + resumir(List.copyOf(sinCorreo)) + ". Agrégalo en Configuración > Coordinadores.");
        }
        return new LecturaBase(asignaciones, advertencias, personas.size());
    }

    private static String resumir(List<String> nombres) {
        int max = 15;
        String lista = String.join(", ", nombres.subList(0, Math.min(max, nombres.size())));
        return nombres.size() > max ? lista + " y " + (nombres.size() - max) + " más" : lista;
    }

    @Transactional
    public byte[] exportar(long operacionId) throws ArchivoExcelException {
        Operacion op = operacion(operacionId);
        return FormatoPlanta.exportar(columnas(op), cargarAsignaciones(operacionId));
    }

    public byte[] plantilla() throws ArchivoExcelException {
        return FormatoPlanta.plantilla(ColumnasPlanta.POR_DEFECTO);
    }

    /**
     * Planta activa para cruzar en un reporte. Si se lee de la base de datos y falla, devuelve una
     * planta vacía con el motivo en sus advertencias (el reporte sigue, sin coordinadores).
     */
    public PlantaActiva cargar(long operacionId) {
        Operacion op = QuarkusTransaction.requiringNew().call(() -> operacion(operacionId));
        if (origen(op) == OrigenPlanta.BASE_DATOS) {
            try {
                LecturaBase lectura = leerDeBase(op, false);
                return new PlantaActiva(lectura.asignaciones(), lectura.advertencias());
            } catch (PlantaException | FuenteDatosException e) {
                return new PlantaActiva(List.of(), List.of(e.getMessage()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new PlantaActiva(List.of(), List.of("La lectura de la planta se interrumpió."));
            }
        }
        return QuarkusTransaction.requiringNew().call(() -> new PlantaActiva(cargarAsignaciones(operacionId), List.of()));
    }

    private static List<Asignacion> cargarAsignaciones(long operacionId) {
        return AsignacionPlanta.deOperacion(operacionId).stream().map(ServicioPlanta::aDominio).toList();
    }

    private static Asignacion aDominio(AsignacionPlanta a) {
        return new Asignacion(a.idAgente, a.nombreAgente, new Contacto(a.coordinadorNombre, a.coordinadorCorreo),
                Textos.separarLista(a.skills));
    }

    private static OrigenPlanta origen(Operacion op) {
        return op.plantaOrigen == null ? OrigenPlanta.ARCHIVO : op.plantaOrigen;
    }

    private static ColumnasPlanta columnas(Operacion op) {
        return new ColumnasPlanta(op.plantaColId, op.plantaColNombre, op.plantaColCoordinador, op.plantaColCorreo,
                op.plantaColSkills == null ? ColumnasPlanta.POR_DEFECTO.skills() : op.plantaColSkills);
    }

    private static ColumnasPlanta validarColumnas(ColumnasPlanta c) {
        ColumnasPlanta d = ColumnasPlanta.POR_DEFECTO;
        if (c == null) {
            return d;
        }
        ColumnasPlanta r = new ColumnasPlanta(valor(c.idAgente(), d.idAgente()), valor(c.nombreAgente(), d.nombreAgente()),
                valor(c.coordinador(), d.coordinador()), valor(c.correoCoordinador(), d.correoCoordinador()),
                valor(c.skills(), d.skills()));
        for (String v : List.of(r.idAgente(), r.nombreAgente(), r.coordinador(), r.correoCoordinador(), r.skills())) {
            if (v.length() > 100) {
                throw new ValidacionException("Los nombres de las columnas son demasiado largos.");
            }
        }
        return r;
    }

    private static String valor(String v, String porDefecto) {
        return v == null || v.isBlank() ? porDefecto : v.trim();
    }

    /** Solo el nombre del archivo, sin rutas ni caracteres raros (se muestra en la página). */
    private static String nombreSeguro(String nombre) {
        String n = nombre == null ? "planta.xlsx" : nombre.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[^\\p{L}\\p{N} ._()-]", "_");
        return recortar(n.isBlank() ? "planta.xlsx" : n, 255);
    }

    private static String recortar(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static Operacion operacion(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + id + ".");
        }
        return op;
    }
}
