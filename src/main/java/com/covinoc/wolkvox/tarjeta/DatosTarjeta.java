package com.covinoc.wolkvox.tarjeta;

import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.notificacion.ResumenAlertas;
import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.util.Tiempo;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Convierte un resumen de alertas en las variables que puede usar la plantilla de la tarjeta.
 * Es la lista de variables que se muestra en el editor.
 */
public final class DatosTarjeta {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    /** Variables generales, para mostrar en el editor: nombre -> descripción. */
    public static final Map<String, String> VARIABLES = variables();
    /** Variables de cada grupo (dentro de "grupos"). */
    public static final Map<String, String> VARIABLES_GRUPO = variablesGrupo();
    /** Variables de cada alerta (dentro de "alertas"). */
    public static final Map<String, String> VARIABLES_ALERTA = variablesAlerta();
    /** Variables de cada desconexión (dentro de "desconexiones"). */
    public static final Map<String, String> VARIABLES_DESCONEXION = variablesDesconexion();

    /**
     * @param raiz      variables para la plantilla
     * @param menciones texto de cada mención ("&lt;at&gt;Laura&lt;/at&gt;") -> correo
     */
    public record Datos(Map<String, Object> raiz, Map<String, String> menciones) {
    }

    private DatosTarjeta() {
    }

    public static Datos construir(ResumenAlertas resumen, int maxFilas, String textoSinCoordinador) {
        return construir(resumen, maxFilas, textoSinCoordinador, PlantillaTarjeta.MAX_DESCONEXIONES);
    }

    /** {@code maxDesconexiones}: cuántas desconexiones se muestran por coordinador; las demás se cuentan en "mas_desconexiones". */
    public static Datos construir(ResumenAlertas resumen, int maxFilas, String textoSinCoordinador, int maxDesconexiones) {
        Map<String, String> menciones = new LinkedHashMap<>();
        Map<String, String> textoPorCorreo = new LinkedHashMap<>();
        // Las desconexiones van en un bloque aparte; "todas" son solo las alertas de tiempo
        List<Infraccion> todas = resumen.infracciones().stream().filter(i -> i.tipo() != TipoRegla.DESCONEXION).toList();
        List<Infraccion> desconexiones = resumen.infracciones().stream().filter(i -> i.tipo() == TipoRegla.DESCONEXION).toList();

        // Grupos por coordinador, en orden de mayor exceso; sin coordinador al final
        Map<String, List<Infraccion>> porCoordinador = new LinkedHashMap<>();
        List<Infraccion> sinCoordinador = new ArrayList<>();
        for (Infraccion i : resumen.infracciones()) {
            i.coordinador().ifPresentOrElse(
                    c -> porCoordinador.computeIfAbsent(clave(c), k -> new ArrayList<>()).add(i),
                    () -> sinCoordinador.add(i));
        }
        if (!sinCoordinador.isEmpty()) {
            porCoordinador.put("", sinCoordinador);
        }

        List<Map<String, Object>> grupos = new ArrayList<>();
        int mostradas = 0;
        for (List<Infraccion> delGrupo : porCoordinador.values()) {
            Contacto coord = delGrupo.get(0).coordinador().orElse(null);
            String mencionCoord = mencion(coord, textoSinCoordinador, menciones, textoPorCorreo);
            List<Map<String, Object>> alertas = new ArrayList<>();
            List<Map<String, Object>> desconectados = new ArrayList<>();
            int desconectadosGrupo = 0;
            for (Infraccion i : delGrupo) {
                if (i.tipo() == TipoRegla.DESCONEXION) {
                    if (desconectadosGrupo++ < maxDesconexiones) {
                        desconectados.add(desconexion(i, mencionCoord));
                    }
                } else if (mostradas < maxFilas) {
                    alertas.add(alerta(i, mencionCoord));
                    mostradas++;
                }
            }
            if (alertas.isEmpty() && desconectados.isEmpty()) {
                continue;
            }
            Map<String, Object> grupo = new LinkedHashMap<>();
            grupo.put("coordinador", mencionCoord);
            grupo.put("coordinador_nombre", coord == null ? textoSinCoordinador : coord.nombreVisible());
            grupo.put("coordinador_correo", coord == null ? "" : coord.correo());
            grupo.put("sin_coordinador", coord == null);
            grupo.put("cantidad", delGrupo.size());
            grupo.put("skills", skillsDe(delGrupo));
            grupo.put("alertas", alertas);
            grupo.put("hay_alertas", !alertas.isEmpty());
            grupo.put("desconexiones", desconectados);
            grupo.put("hay_desconexiones", !desconectados.isEmpty());
            grupo.put("total_desconexiones", desconectadosGrupo);
            grupo.put("mas_desconexiones", desconectadosGrupo - desconectados.size());
            grupo.put("hay_mas_desconexiones", desconectadosGrupo > desconectados.size());
            grupos.add(grupo);
        }

        List<Map<String, Object>> plana = new ArrayList<>();
        for (int i = 0; i < Math.min(maxFilas, todas.size()); i++) {
            Infraccion inf = todas.get(i);
            plana.add(alerta(inf, mencion(inf.coordinador().orElse(null), textoSinCoordinador, menciones, textoPorCorreo)));
        }

        int visibles = Math.min(maxFilas, todas.size());
        Map<String, Object> raiz = new LinkedHashMap<>();
        raiz.put("operacion", resumen.operacion());
        raiz.put("fecha", resumen.fecha().format(FECHA));
        raiz.put("hora", resumen.fecha().format(HORA));
        raiz.put("origen", resumen.origen().etiqueta());
        raiz.put("total_alertas", todas.size());
        raiz.put("total_agentes", todas.stream().map(i -> i.agente().id()).distinct().count());
        raiz.put("archivo", resumen.excelNombre() == null ? "" : resumen.excelNombre());
        raiz.put("skills_filtro", resumen.skillsFiltro().isEmpty() ? "todas" : String.join(", ", resumen.skillsFiltro()));
        raiz.put("skills", skillsDe(todas));
        raiz.put("alertas_dia", resumen.alertasDia());
        raiz.put("agentes_dia", resumen.agentesDia());
        raiz.put("mostradas", visibles);
        raiz.put("mas_alertas", todas.size() - visibles);
        raiz.put("hay_mas", todas.size() > visibles);
        raiz.put("grupos", grupos);
        raiz.put("alertas", plana);
        raiz.put("hay_alertas", !plana.isEmpty());
        // Lista sin agrupar: también máximo maxDesconexiones por coordinador
        List<Map<String, Object>> planaDesconexiones = new ArrayList<>();
        Map<String, Integer> porCoord = new HashMap<>();
        for (Infraccion d : desconexiones) {
            String k = d.coordinador().map(DatosTarjeta::clave).orElse("");
            if (porCoord.merge(k, 1, Integer::sum) <= maxDesconexiones) {
                planaDesconexiones.add(desconexion(d, mencion(d.coordinador().orElse(null), textoSinCoordinador, menciones, textoPorCorreo)));
            }
        }
        raiz.put("desconexiones", planaDesconexiones);
        raiz.put("total_desconexiones", desconexiones.size());
        raiz.put("hay_desconexiones", !desconexiones.isEmpty());
        raiz.put("mas_desconexiones", desconexiones.size() - planaDesconexiones.size());
        raiz.put("hay_mas_desconexiones", desconexiones.size() > planaDesconexiones.size());
        return new Datos(raiz, menciones);
    }

    private static Map<String, Object> alerta(Infraccion i, String coordinador) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("agente", i.agente().nombreVisible());
        a.put("id_agente", i.agente().id());
        a.put("estado", i.agente().estado());
        a.put("regla", i.tipo() == TipoRegla.METRICA ? i.regla() + " (acum.)" : i.regla());
        a.put("tipo", i.tipo().etiqueta());
        a.put("tiempo", Tiempo.formato(i.valorSeg()));
        a.put("limite", Tiempo.formato(i.umbralSeg()));
        a.put("exceso", "+" + Tiempo.formato(i.excesoSeg()));
        a.put("coordinador", coordinador);
        a.put("skill", i.skills().isEmpty() ? "—" : i.skillsTexto());
        return a;
    }

    /**
     * Una desconexión: en la infracción, {@code regla} es la hora desde la que está desconectado (HH:mm)
     * y {@code valorSeg} los segundos que lleva. No se muestra límite.
     */
    private static Map<String, Object> desconexion(Infraccion i, String coordinador) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("agente", i.agente().nombreVisible());
        d.put("id_agente", i.agente().id());
        d.put("desde", i.regla());
        d.put("transcurrido", transcurrido(i.valorSeg()));
        d.put("coordinador", coordinador);
        return d;
    }

    /** 2820 -> "47 min"; 5700 -> "1 h 35 min". */
    static String transcurrido(long segundos) {
        long minutos = Math.max(0, segundos) / 60;
        return minutos < 60 ? minutos + " min" : (minutos / 60) + " h " + (minutos % 60) + " min";
    }

    /** Skills distintas de un grupo de alertas, unidas con coma. */
    private static String skillsDe(List<Infraccion> alertas) {
        Map<String, String> unicas = new LinkedHashMap<>();
        alertas.forEach(i -> i.skills().forEach(s -> unicas.putIfAbsent(Textos.normalizar(s), s)));
        return unicas.isEmpty() ? "—" : String.join(", ", unicas.values());
    }

    /** Coordinador con correo -> "&lt;at&gt;Nombre&lt;/at&gt;" (se etiqueta). Sin correo -> solo el nombre. */
    private static String mencion(Contacto c, String textoSinCoordinador, Map<String, String> menciones,
                                  Map<String, String> textoPorCorreo) {
        if (c == null) {
            return textoSinCoordinador;
        }
        if (!c.tieneCorreo()) {
            return c.nombreVisible();
        }
        String correo = c.correo().toLowerCase();
        return textoPorCorreo.computeIfAbsent(correo, k -> {
            String texto = "<at>" + c.nombreVisible() + "</at>";
            if (menciones.containsKey(texto)) {
                // Dos coordinadores con el mismo nombre: se distinguen por correo
                texto = "<at>" + c.nombreVisible() + " (" + c.correo() + ")</at>";
            }
            menciones.put(texto, c.correo());
            return texto;
        });
    }

    private static String clave(Contacto c) {
        return c.tieneCorreo() ? c.correo().toLowerCase() : Textos.normalizar(c.nombre());
    }

    private static Map<String, String> variables() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("operacion", "Nombre de la operación");
        v.put("fecha", "Fecha del reporte (2026-10-20)");
        v.put("hora", "Hora del reporte (15:15)");
        v.put("origen", "automático o manual");
        v.put("total_alertas", "Cantidad de alertas de este corte");
        v.put("total_agentes", "Cantidad de agentes con alerta");
        v.put("mostradas", "Alertas que caben en la tarjeta");
        v.put("mas_alertas", "Alertas que no caben en la tarjeta");
        v.put("hay_mas", "true si hay alertas que no caben");
        v.put("archivo", "Nombre del Excel del reporte (acumulado del día)");
        v.put("skills_filtro", "Skills seleccionadas en la operación (o 'todas')");
        v.put("skills", "Skills de las alertas de este corte");
        v.put("alertas_dia", "Alertas acumuladas en el día (incluye este corte)");
        v.put("agentes_dia", "Agentes con alerta en el día");
        v.put("grupos", "Lista de grupos por coordinador (usar con $data)");
        v.put("alertas", "Lista de alertas (usar con $data)");
        v.put("hay_alertas", "true si hay alertas de tiempo");
        v.put("desconexiones", "Lista de desconexiones (usar con $data)");
        v.put("total_desconexiones", "Cantidad de desconexiones reportadas");
        v.put("hay_desconexiones", "true si hay desconexiones");
        v.put("mas_desconexiones", "Desconexiones que no se muestran (por encima del máximo por coordinador)");
        v.put("hay_mas_desconexiones", "true si hay desconexiones que no se muestran");
        return v;
    }

    private static Map<String, String> variablesGrupo() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("coordinador", "Coordinador etiquetado (@) o el texto de 'sin coordinador'");
        v.put("coordinador_nombre", "Nombre del coordinador, sin etiquetar");
        v.put("coordinador_correo", "Correo del coordinador");
        v.put("cantidad", "Alertas y desconexiones del grupo");
        v.put("skills", "Skills de las alertas del grupo");
        v.put("sin_coordinador", "true si son agentes que no están en la planta activa");
        v.put("alertas", "Alertas del grupo (usar con $data)");
        v.put("hay_alertas", "true si el grupo tiene alertas de tiempo");
        v.put("desconexiones", "Desconexiones del grupo (usar con $data)");
        v.put("hay_desconexiones", "true si el grupo tiene desconexiones");
        v.put("total_desconexiones", "Desconexiones del coordinador (todas)");
        v.put("mas_desconexiones", "Desconexiones del coordinador que no se muestran");
        v.put("hay_mas_desconexiones", "true si el coordinador tiene más desconexiones de las que se muestran");
        return v;
    }

    private static Map<String, String> variablesDesconexion() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("agente", "Nombre del agente");
        v.put("id_agente", "ID del agente en Wolkvox");
        v.put("desde", "Hora desde la que está desconectado (HH:mm)");
        v.put("transcurrido", "Tiempo que lleva desconectado (1 h 35 min)");
        v.put("coordinador", "Coordinador del agente (@)");
        return v;
    }

    private static Map<String, String> variablesAlerta() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("agente", "Nombre del agente");
        v.put("id_agente", "ID del agente en Wolkvox");
        v.put("estado", "Estado actual en Wolkvox");
        v.put("regla", "Regla que excedió");
        v.put("tipo", "Estado o Métrica");
        v.put("tiempo", "Tiempo actual (HH:MM:SS)");
        v.put("limite", "Tiempo límite (HH:MM:SS)");
        v.put("exceso", "Cuánto se pasó (+HH:MM:SS)");
        v.put("coordinador", "Coordinador del agente (@)");
        v.put("skill", "Skill(s) por las que se reporta la alerta");
        return v;
    }
}
