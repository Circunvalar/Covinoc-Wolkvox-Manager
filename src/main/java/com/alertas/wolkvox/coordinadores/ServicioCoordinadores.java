package com.alertas.wolkvox.coordinadores;

import com.alertas.wolkvox.error.PlantaException;
import com.alertas.wolkvox.error.ValidacionException;
import com.alertas.wolkvox.operacion.Division;
import com.alertas.wolkvox.planta.PersonaBase;
import com.alertas.wolkvox.planta.PlantaBaseDatos;
import com.alertas.wolkvox.seguridad.Auditoria;
import com.alertas.wolkvox.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Lista de coordinadores que salen de las tablas de las tres divisiones, con el correo que se les
 * pone a mano (guardado en el Excel de coordinadores). El correo es único por nombre.
 */
@ApplicationScoped
public class ServicioCoordinadores {

    private static final Duration VIGENCIA_BASE = Duration.ofMinutes(5);

    @Inject
    PlantaBaseDatos baseDatos;

    @Inject
    ArchivoCoordinadores archivo;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    /**
     * @param enBase  si aparece en alguna tabla de la base analítica (si no, solo está en el Excel)
     * @param agentes personas activas a su cargo en la base
     */
    public record Coordinador(String nombre, String correo, String division, List<String> vehiculos, int agentes,
                              boolean enBase) {
    }

    /** @param errores divisiones que no se pudieron leer de la base (la lista sale igual con las demás) */
    public record ListaCoordinadores(boolean baseConfigurada, String archivo, List<Coordinador> coordinadores,
                                     int sinCorreo, List<String> errores) {
    }

    private record DeBase(String nombre, Set<String> divisiones, Set<String> vehiculos, int agentes) {
    }

    private Map<String, DeBase> cacheBase;
    private Instant cacheBaseEn;

    public ListaCoordinadores listar(boolean recargar) {
        List<String> errores = new ArrayList<>();
        Map<String, DeBase> base = deBase(recargar, errores);
        Map<String, ArchivoCoordinadores.Fila> excel = archivo.leer();

        Map<String, Coordinador> todos = new LinkedHashMap<>();
        base.forEach((clave, b) -> {
            ArchivoCoordinadores.Fila f = excel.get(clave);
            todos.put(clave, new Coordinador(b.nombre(), f == null ? "" : f.correo(), String.join(", ", b.divisiones()),
                    List.copyOf(b.vehiculos()), b.agentes(), true));
        });
        excel.forEach((clave, f) -> todos.computeIfAbsent(clave, k -> new Coordinador(f.coordinador(), f.correo(),
                f.division(), Textos.separarLista(f.vehiculos()), 0, false)));

        List<Coordinador> lista = new ArrayList<>(todos.values());
        lista.sort((a, b) -> Textos.normalizar(a.nombre()).compareTo(Textos.normalizar(b.nombre())));
        int sinCorreo = (int) lista.stream().filter(c -> c.enBase() && !c.correo().contains("@")).count();
        return new ListaCoordinadores(baseDatos.estado().configurada(), archivo.ruta().toString(), lista, sinCorreo,
                errores);
    }

    /** Guarda (o borra, si viene vacío) el correo de un coordinador en el Excel. */
    public Coordinador guardarCorreo(String nombre, String correo) {
        String n = nombre == null ? "" : nombre.trim().replaceAll("\\s+", " ");
        if (n.isEmpty() || n.length() > 200) {
            throw new ValidacionException("Falta el nombre del coordinador.");
        }
        String c = correo == null ? "" : correo.trim();
        if (!c.isEmpty() && (c.length() > 200 || !c.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))) {
            throw new ValidacionException("El correo de " + n + " no es válido.");
        }
        ListaCoordinadores lista = listar(false);
        Map<String, ArchivoCoordinadores.Fila> filas = new LinkedHashMap<>();
        for (Coordinador k : lista.coordinadores()) {
            filas.put(Textos.normalizar(k.nombre()), new ArchivoCoordinadores.Fila(k.nombre(), k.correo(), k.division(),
                    String.join(", ", k.vehiculos())));
        }
        String clave = Textos.normalizar(n);
        ArchivoCoordinadores.Fila anterior = filas.get(clave);
        filas.put(clave, new ArchivoCoordinadores.Fila(anterior == null ? n : anterior.coordinador(), c,
                anterior == null ? "" : anterior.division(), anterior == null ? "" : anterior.vehiculos()));
        archivo.guardar(filas.values());
        auditoria.registrar("correo-coordinador", "coordinador=" + n + (c.isEmpty() ? " (correo borrado)" : " correo=" + c));
        return listar(false).coordinadores().stream()
                .filter(k -> Textos.normalizar(k.nombre()).equals(clave)).findFirst()
                .orElseThrow();
    }

    private synchronized Map<String, DeBase> deBase(boolean recargar, List<String> errores) {
        if (!baseDatos.estado().configurada()) {
            return Map.of();
        }
        if (!recargar && cacheBase != null && cacheBaseEn.plus(VIGENCIA_BASE).isAfter(reloj.instant())) {
            return cacheBase;
        }
        Map<String, DeBase> base = new LinkedHashMap<>();
        boolean completo = true;
        for (Division d : Division.values()) {
            try {
                for (PersonaBase p : baseDatos.personal(d)) {
                    if (p.coordinador().isEmpty()) {
                        continue;
                    }
                    String clave = Textos.normalizar(p.coordinador());
                    DeBase anterior = base.get(clave);
                    Set<String> divisiones = anterior == null ? new TreeSet<>() : new TreeSet<>(anterior.divisiones());
                    Set<String> vehiculos = anterior == null ? new TreeSet<>() : new TreeSet<>(anterior.vehiculos());
                    divisiones.add(d.name());
                    if (!p.vehiculo().isEmpty()) {
                        vehiculos.add(p.vehiculo());
                    }
                    base.put(clave, new DeBase(anterior == null ? p.coordinador() : anterior.nombre(), divisiones, vehiculos,
                            (anterior == null ? 0 : anterior.agentes()) + 1));
                }
            } catch (PlantaException e) {
                completo = false;
                errores.add(d.name() + ": " + e.getMessage());
            }
        }
        if (completo) {
            cacheBase = Map.copyOf(base);
            cacheBaseEn = reloj.instant();
        }
        return base;
    }
}
