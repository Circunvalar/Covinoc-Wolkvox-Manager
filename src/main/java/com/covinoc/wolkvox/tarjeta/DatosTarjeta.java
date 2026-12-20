package com.covinoc.wolkvox.tarjeta;

import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.notificacion.ResumenAlertas;
import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.util.Tiempo;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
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

    /**
     * @param raiz      variables para la plantilla
     * @param menciones texto de cada mención ("&lt;at&gt;Laura&lt;/at&gt;") -> correo
     */
    public record Datos(Map<String, Object> raiz, Map<String, String> menciones) {
    }

    private DatosTarjeta() {
    }

    public static Datos construir(ResumenAlertas resumen, int maxFilas, String textoSinCoordinador) {
        Map<String, String> menciones = new LinkedHashMap<>();
        Map<String, String> textoPorCorreo = new LinkedHashMap<>();
        List<Infraccion> todas = resumen.infracciones();

        // Grupos por coordinador, en orden de mayor exceso; sin coordinador al final
        Map<String, List<Infraccion>> porCoordinador = new LinkedHashMap<>();
        List<Infraccion> sinCoordinador = new ArrayList<>();
        for (Infraccion i : todas) {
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
            if (mostradas >= maxFilas) {
                break;
            }
            Contacto coord = delGrupo.get(0).coordinador().orElse(null);
            List<Map<String, Object>> alertas = new ArrayList<>();
            for (Infraccion i : delGrupo) {
                if (mostradas >= maxFilas) {
                    break;
                }
                alertas.add(alerta(i, mencion(i.coordinador().orElse(null), textoSinCoordinador, menciones, textoPorCorreo)));
                mostradas++;
            }
            Map<String, Object> grupo = new LinkedHashMap<>();
            grupo.put("coordinador", mencion(coord, textoSinCoordinador, menciones, textoPorCorreo));
            grupo.put("coordinador_nombre", coord == null ? textoSinCoordinador : coord.nombreVisible());
            grupo.put("coordinador_correo", coord == null ? "" : coord.correo());
            grupo.put("sin_coordinador", coord == null);
            grupo.put("cantidad", delGrupo.size());
            grupo.put("skills", skillsDe(delGrupo));
            grupo.put("alertas", alertas);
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
        return v;
    }

    private static Map<String, String> variablesGrupo() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put("coordinador", "Coordinador etiquetado (@) o el texto de 'sin coordinador'");
        v.put("coordinador_nombre", "Nombre del coordinador, sin etiquetar");
        v.put("coordinador_correo", "Correo del coordinador");
        v.put("cantidad", "Alertas del grupo");
        v.put("skills", "Skills de las alertas del grupo");
        v.put("sin_coordinador", "true si son agentes que no están en la planta activa");
        v.put("alertas", "Alertas del grupo (usar con $data)");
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
