package com.alertas.wolkvox.reglas;

import com.alertas.wolkvox.dominio.TipoRegla;
import com.alertas.wolkvox.error.ArchivoExcelException;
import com.alertas.wolkvox.error.NoEncontradoException;
import com.alertas.wolkvox.error.ReglasException;
import com.alertas.wolkvox.error.ValidacionException;
import com.alertas.wolkvox.persistencia.Operacion;
import com.alertas.wolkvox.persistencia.Regla;
import com.alertas.wolkvox.reglas.FormatoReglas.FilaRegla;
import com.alertas.wolkvox.reglas.FormatoReglas.LecturaReglas;
import com.alertas.wolkvox.seguridad.Auditoria;
import com.alertas.wolkvox.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reglas de tiempo de cada operación: se editan en una tabla de la página o con un Excel. */
@ApplicationScoped
public class ServicioReglas {

    @Inject
    Auditoria auditoria;

    /** Una fila de la tabla de reglas de la página (el tiempo va en minutos). */
    public record ReglaDto(String nombre, double minutos, boolean activa, String notas) {
    }

    /**
     * @param estadosVistos estados que llegaron de Wolkvox en el último reporte (para agregarlos fácil)
     */
    public record ReglasOperacion(List<ReglaDto> estados, List<ReglaDto> metricas, List<String> estadosVistos,
                                  List<String> advertencias) {
    }

    @Transactional
    public ReglasOperacion obtener(long operacionId) {
        Operacion op = operacion(operacionId);
        List<ReglaDto> estados = new ArrayList<>();
        List<ReglaDto> metricas = new ArrayList<>();
        for (Regla r : Regla.deOperacion(operacionId)) {
            ReglaDto dto = new ReglaDto(r.nombre, r.limiteSegundos / 60.0, r.activa, r.notas == null ? "" : r.notas);
            (r.tipo == TipoRegla.ESTADO ? estados : metricas).add(dto);
        }
        List<String> vistos = op.estadosVistos == null || op.estadosVistos.isBlank()
                ? List.of() : List.of(op.estadosVistos.split("\n"));
        return new ReglasOperacion(estados, metricas, vistos, List.of());
    }

    /** Reemplaza todas las reglas. Si alguna fila es inválida no se guarda nada y se dice cuál. */
    @Transactional
    public ReglasOperacion guardar(long operacionId, ReglasOperacion reglas) {
        Operacion op = operacion(operacionId);
        if (reglas == null) {
            throw new ValidacionException("Faltan las reglas.");
        }
        List<String> errores = new ArrayList<>();
        List<FilaRegla> estados = validar("Estados", reglas.estados(), errores);
        List<FilaRegla> metricas = validar("Métricas", reglas.metricas(), errores);
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        reemplazar(operacionId, estados, metricas);
        marcarCambio(op, "guardar-reglas", estados.size(), metricas.size());
        return obtener(operacionId);
    }

    @Transactional
    public byte[] exportarExcel(long operacionId) throws ArchivoExcelException {
        ReglasOperacion r = obtener(operacionId);
        return FormatoReglas.crear(aFilas(r.estados()), aFilas(r.metricas()));
    }

    /** Importa un Excel: reemplaza las reglas por las filas válidas y devuelve los avisos. */
    @Transactional
    public ReglasOperacion importarExcel(long operacionId, byte[] contenido, String nombreArchivo) throws ReglasException {
        Operacion op = operacion(operacionId);
        LecturaReglas lectura = FormatoReglas.leer(contenido, nombreArchivo);
        if (lectura.estados().isEmpty() && lectura.metricas().isEmpty()) {
            List<String> errores = new ArrayList<>(List.of("El archivo no tiene reglas válidas; no se cambió nada."));
            errores.addAll(lectura.advertencias());
            throw new ValidacionException(errores);
        }
        reemplazar(operacionId, lectura.estados(), lectura.metricas());
        marcarCambio(op, "importar-reglas", lectura.estados().size(), lectura.metricas().size());
        ReglasOperacion guardadas = obtener(operacionId);
        return new ReglasOperacion(guardadas.estados(), guardadas.metricas(), guardadas.estadosVistos(),
                lectura.advertencias());
    }

    /** Reglas activas para evaluar un reporte. */
    @Transactional
    public ReglasTiempo activas(long operacionId) {
        Map<String, Long> estados = new LinkedHashMap<>();
        Map<String, Long> metricas = new LinkedHashMap<>();
        for (Regla r : Regla.deOperacion(operacionId)) {
            if (r.activa) {
                (r.tipo == TipoRegla.ESTADO ? estados : metricas).put(r.nombre, r.limiteSegundos);
            }
        }
        return new ReglasTiempo(estados, metricas, List.of());
    }

    private static List<FilaRegla> validar(String hoja, List<ReglaDto> filas, List<String> errores) {
        List<FilaRegla> validas = new ArrayList<>();
        if (filas == null) {
            return validas;
        }
        if (filas.size() > 500) {
            errores.add(hoja + ": máximo 500 reglas.");
            return validas;
        }
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < filas.size(); i++) {
            ReglaDto f = filas.get(i);
            String donde = hoja + ", fila " + (i + 1);
            String nombre = f == null || f.nombre() == null ? "" : f.nombre().trim();
            if (nombre.isEmpty()) {
                errores.add(donde + ": falta el nombre.");
                continue;
            }
            if (nombre.length() > 100) {
                errores.add(donde + ": el nombre es demasiado largo (máx. 100).");
                continue;
            }
            if (!vistos.add(Textos.normalizar(nombre))) {
                errores.add(donde + ": '" + nombre + "' está repetido.");
                continue;
            }
            if (!(f.minutos() > 0) || f.minutos() > 1440) {
                errores.add(donde + " ('" + nombre + "'): el tiempo límite debe estar entre 0,01 y 1440 minutos.");
                continue;
            }
            String notas = f.notas() == null ? "" : f.notas().trim();
            validas.add(new FilaRegla(nombre, Math.round(f.minutos() * 60), f.activa(),
                    notas.length() > 500 ? notas.substring(0, 500) : notas));
        }
        return validas;
    }

    private static void reemplazar(long operacionId, List<FilaRegla> estados, List<FilaRegla> metricas) {
        Regla.delete("operacionId", operacionId);
        Regla.flush();
        insertar(operacionId, TipoRegla.ESTADO, estados);
        insertar(operacionId, TipoRegla.METRICA, metricas);
    }

    private static void insertar(long operacionId, TipoRegla tipo, List<FilaRegla> filas) {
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

    private static List<FilaRegla> aFilas(List<ReglaDto> dtos) {
        return dtos.stream().map(d -> new FilaRegla(d.nombre(), Math.round(d.minutos() * 60), d.activa(), d.notas())).toList();
    }

    private void marcarCambio(Operacion op, String accion, int estados, int metricas) {
        op.actualizadaPor = auditoria.usuario();
        // Las reglas ya no son las de un perfil guardado (al aplicar un perfil se vuelve a marcar)
        op.perfilActivo = null;
        auditoria.registrar(accion, "operacion=" + op.id + " (" + op.nombre + ") estados=" + estados + " metricas=" + metricas);
    }

    private static Operacion operacion(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + id + ".");
        }
        return op;
    }
}
