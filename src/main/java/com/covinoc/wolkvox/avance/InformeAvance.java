package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.util.Textos;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Avance de una o varias campañas preview, cruzado con la planta activa (nombre y coordinador por
 * agent_id). Las asignadas y las free van en tablas separadas: en una free nadie tiene registros
 * propios, así que por agente solo hay gestionados y su parte del total.
 */
public record InformeAvance(String operacion, LocalDateTime fecha, List<FilaCampana> campanas,
                            List<FilaAgente> asignadas, List<FilaFree> free, List<FilaCoordinador> coordinadores,
                            Map<String, String> correos, List<FilaDetalle> detalle) {

    /**
     * correos: nombre del coordinador -> correo de la planta (para etiquetarlo en Teams).
     * detalle: una fila por agente en cada campaña (para el Excel por asesor).
     */
    public InformeAvance {
        correos = correos == null ? Map.of() : Map.copyOf(correos);
        detalle = detalle == null ? List.of() : List.copyOf(detalle);
    }

    public InformeAvance(String operacion, LocalDateTime fecha, List<FilaCampana> campanas, List<FilaAgente> asignadas,
                         List<FilaFree> free, List<FilaCoordinador> coordinadores, Map<String, String> correos) {
        this(operacion, fecha, campanas, asignadas, free, coordinadores, correos, List.of());
    }

    public InformeAvance(String operacion, LocalDateTime fecha, List<FilaCampana> campanas, List<FilaAgente> asignadas,
                         List<FilaFree> free, List<FilaCoordinador> coordinadores) {
        this(operacion, fecha, campanas, asignadas, free, coordinadores, Map.of(), List.of());
    }

    public static final String SIN_PLANTA = "Sin planta";
    public static final String SIN_AGENTE = "(sin agente)";

    public record FilaCampana(String campaignId, String nombre, boolean asignada, boolean detectado,
                              int cargados, int gestionados, int pendientes, double porcentaje) {
        public String tipo() {
            return (asignada ? "Asignada" : "Free") + (detectado ? " (detectada)" : "");
        }
    }

    /** Agente en campañas asignadas: sus registros, pendientes, gestionados y %. */
    public record FilaAgente(String ext, String nombre, String coordinador, int cargados, int pendientes,
                             int gestionados, double porcentaje) {
    }

    /** Agente en campañas free: lo que gestionó y su parte del total gestionado. */
    public record FilaFree(String ext, String nombre, String coordinador, int gestionados, double participacion) {
    }

    /**
     * Un agente en una campaña. En una asignada: sus registros (cargados), gestionados y %. En una free:
     * cargados en 0 y porcentaje = su parte de lo gestionado en esa campaña.
     */
    public record FilaDetalle(String ext, String nombre, String coordinador, String campaignId, String campana,
                              boolean asignada, int cargados, int gestionados, double porcentaje) {
        public int pendientes() {
            return cargados - gestionados;
        }
    }

    public record FilaCoordinador(String coordinador, int agentes, int cargados, int pendientes, int gestionados,
                                  double porcentaje, int gestionadosFree) {
    }

    public boolean hayAsignadas() {
        return campanas.stream().anyMatch(FilaCampana::asignada);
    }

    public boolean hayFree() {
        return campanas.stream().anyMatch(c -> !c.asignada());
    }

    public FilaCampana total() {
        int cargados = campanas.stream().mapToInt(FilaCampana::cargados).sum();
        int gestionados = campanas.stream().mapToInt(FilaCampana::gestionados).sum();
        return new FilaCampana("", "Total", false, false, cargados, gestionados, cargados - gestionados,
                porcentaje(gestionados, cargados));
    }

    static double porcentaje(int parte, int total) {
        return total <= 0 ? 0 : (double) parte / total;
    }

    public static InformeAvance construir(String operacion, LocalDateTime fecha, List<ConteoCampana> conteos, PlantaActiva planta) {
        List<FilaCampana> campanas = new ArrayList<>();
        Map<String, int[]> asignadas = new TreeMap<>(); // ext -> {cargados, gestionados}
        Map<String, Integer> free = new TreeMap<>();
        int totalFree = 0;
        for (ConteoCampana c : conteos) {
            campanas.add(new FilaCampana(c.campaignId(), c.nombre(), c.asignada(), c.detectado(), c.cargados(),
                    c.gestionados(), c.pendientes(), porcentaje(c.gestionados(), c.cargados())));
            if (c.asignada()) {
                c.cargadosPorAgente().forEach((ext, n) -> asignadas.computeIfAbsent(ext, k -> new int[2])[0] += n);
                c.gestionadosPorAgente().forEach((ext, n) -> asignadas.computeIfAbsent(ext, k -> new int[2])[1] += n);
            } else {
                for (Map.Entry<String, Integer> e : c.gestionadosPorAgente().entrySet()) {
                    free.merge(e.getKey(), e.getValue(), Integer::sum);
                    totalFree += e.getValue();
                }
            }
        }

        Map<String, String[]> personas = new HashMap<>();
        Map<String, String> correos = new HashMap<>();
        java.util.function.Function<String, String[]> persona = ext -> personas.computeIfAbsent(ext, k -> {
            if (k.isEmpty()) {
                return new String[]{SIN_AGENTE, SIN_PLANTA};
            }
            Asignacion a = planta.buscar(new Agente(k, null, "", 0, null)).orElse(null);
            if (a == null) {
                return new String[]{"", SIN_PLANTA};
            }
            String coordinador = a.coordinador() == null || Textos.vacio(a.coordinador().nombreVisible())
                    ? SIN_PLANTA : a.coordinador().nombreVisible();
            if (a.coordinador() != null && a.coordinador().tieneCorreo()) {
                correos.putIfAbsent(coordinador, a.coordinador().correo());
            }
            return new String[]{Textos.vacio(a.nombreAgente()) ? "" : a.nombreAgente(), coordinador};
        });

        List<FilaAgente> filasAsignadas = new ArrayList<>();
        asignadas.forEach((ext, n) -> {
            String[] p = persona.apply(ext);
            filasAsignadas.add(new FilaAgente(ext, p[0], p[1], n[0], n[0] - n[1], n[1], porcentaje(n[1], n[0])));
        });
        filasAsignadas.sort(Comparator.comparing((FilaAgente f) -> ordenCoordinador(f.coordinador()))
                .thenComparingDouble(FilaAgente::porcentaje).thenComparing(FilaAgente::nombre));

        List<FilaFree> filasFree = new ArrayList<>();
        int totalGestionFree = totalFree;
        free.forEach((ext, n) -> {
            String[] p = persona.apply(ext);
            filasFree.add(new FilaFree(ext.isEmpty() ? "" : ext, p[0], p[1], n, porcentaje(n, totalGestionFree)));
        });
        filasFree.sort(Comparator.comparing((FilaFree f) -> ordenCoordinador(f.coordinador()))
                .thenComparingInt(FilaFree::gestionados).thenComparing(FilaFree::nombre));

        Map<String, int[]> porCoordinador = new LinkedHashMap<>(); // {agentes, cargados, gestionados, gestionadosFree}
        for (FilaAgente f : filasAsignadas) {
            int[] t = porCoordinador.computeIfAbsent(f.coordinador(), k -> new int[4]);
            t[0]++;
            t[1] += f.cargados();
            t[2] += f.gestionados();
        }
        for (FilaFree f : filasFree) {
            int[] t = porCoordinador.computeIfAbsent(f.coordinador(), k -> new int[4]);
            if (!asignadas.containsKey(f.ext())) {
                t[0]++;
            }
            t[3] += f.gestionados();
        }
        List<FilaCoordinador> coordinadores = new ArrayList<>();
        porCoordinador.forEach((nombre, t) -> coordinadores.add(
                new FilaCoordinador(nombre, t[0], t[1], t[1] - t[2], t[2], porcentaje(t[2], t[1]), t[3])));
        coordinadores.sort(Comparator.comparing(f -> ordenCoordinador(f.coordinador())));

        List<FilaDetalle> detalle = new ArrayList<>();
        Map<String, Integer> ordenCampana = new HashMap<>();
        for (ConteoCampana c : conteos) {
            ordenCampana.putIfAbsent(c.campaignId(), ordenCampana.size());
            Map<String, int[]> porAgente = new TreeMap<>();
            if (c.asignada()) {
                c.cargadosPorAgente().forEach((ext, n) -> porAgente.computeIfAbsent(ext, k -> new int[2])[0] += n);
            }
            c.gestionadosPorAgente().forEach((ext, n) -> porAgente.computeIfAbsent(ext, k -> new int[2])[1] += n);
            porAgente.forEach((ext, n) -> {
                String[] p = persona.apply(ext);
                detalle.add(new FilaDetalle(ext, p[0], p[1], c.campaignId(), c.nombre(), c.asignada(),
                        c.asignada() ? n[0] : 0, n[1],
                        c.asignada() ? porcentaje(n[1], n[0]) : porcentaje(n[1], c.gestionados())));
            });
        }
        detalle.sort(Comparator.comparing((FilaDetalle f) -> ordenCoordinador(f.coordinador()))
                .thenComparing(f -> Textos.normalizar(f.nombre())).thenComparing(FilaDetalle::ext)
                .thenComparingInt(f -> ordenCampana.get(f.campaignId())));
        return new InformeAvance(operacion, fecha, campanas, filasAsignadas, filasFree, coordinadores, correos, detalle);
    }

    /** Coordinadores en orden alfabético y "Sin planta" al final. */
    private static String ordenCoordinador(String coordinador) {
        return (SIN_PLANTA.equals(coordinador) ? "~" : "") + Textos.normalizar(coordinador);
    }
}
