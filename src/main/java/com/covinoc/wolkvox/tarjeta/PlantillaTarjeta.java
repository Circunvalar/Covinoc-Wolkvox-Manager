package com.covinoc.wolkvox.tarjeta;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Cómo se ve la tarjeta de Teams de una operación. Se edita desde la página.
 * <ul>
 *   <li><b>VISUAL</b>: formulario sencillo (textos con variables como {operacion}, color, columnas...).</li>
 *   <li><b>AVANZADO</b>: JSON de Adaptive Card con la sintaxis de plantillas de Microsoft
 *       (${variable}, $data, $when) en {@link #jsonAvanzado}.</li>
 * </ul>
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PlantillaTarjeta(
        Modo modo,
        String titulo,
        ColorTexto colorTitulo,
        String subtitulo,
        String mensaje,
        boolean agruparPorCoordinador,
        String encabezadoGrupo,
        String textoSinCoordinador,
        List<Columna> columnas,
        boolean resaltarExceso,
        int maxFilas,
        String piePagina,
        String jsonAvanzado,
        String tituloDesconexiones,
        String lineaDesconexion,
        String tituloSoloDesconexiones,
        int maxDesconexiones,
        String textoMasDesconexiones) {

    public static final int MAX_FILAS_LIMITE = 100;
    public static final String TITULO_DESCONEXIONES = "🔌 Desconexiones";
    public static final String LINEA_DESCONEXION = "**{agente}** · desconectado desde las {desde} · lleva {transcurrido}";
    /** Título de la tarjeta cuando un reporte solo trae desconexiones (sin alertas de tiempo). */
    public static final String TITULO_SOLO_DESCONEXIONES = "🔌 Agentes desconectados";
    /** Máximo de desconexiones que se muestran por coordinador; las demás se resumen en una línea. */
    public static final int MAX_DESCONEXIONES = 5;
    public static final int MAX_DESCONEXIONES_LIMITE = 50;
    public static final String TEXTO_MAS_DESCONEXIONES = "… y {mas_desconexiones} desconectado(s) más";

    /** Para plantillas guardadas antes del máximo de desconexiones por coordinador. */
    public PlantillaTarjeta(Modo modo, String titulo, ColorTexto colorTitulo, String subtitulo, String mensaje,
                            boolean agruparPorCoordinador, String encabezadoGrupo, String textoSinCoordinador,
                            List<Columna> columnas, boolean resaltarExceso, int maxFilas, String piePagina, String jsonAvanzado,
                            String tituloDesconexiones, String lineaDesconexion, String tituloSoloDesconexiones) {
        this(modo, titulo, colorTitulo, subtitulo, mensaje, agruparPorCoordinador, encabezadoGrupo, textoSinCoordinador,
                columnas, resaltarExceso, maxFilas, piePagina, jsonAvanzado, tituloDesconexiones, lineaDesconexion,
                tituloSoloDesconexiones, 0, null);
    }

    /** Para plantillas guardadas antes del bloque de desconexiones. */
    public PlantillaTarjeta(Modo modo, String titulo, ColorTexto colorTitulo, String subtitulo, String mensaje,
                            boolean agruparPorCoordinador, String encabezadoGrupo, String textoSinCoordinador,
                            List<Columna> columnas, boolean resaltarExceso, int maxFilas, String piePagina, String jsonAvanzado) {
        this(modo, titulo, colorTitulo, subtitulo, mensaje, agruparPorCoordinador, encabezadoGrupo, textoSinCoordinador,
                columnas, resaltarExceso, maxFilas, piePagina, jsonAvanzado, null, null, null, 0, null);
    }

    public enum Modo { VISUAL, AVANZADO }

    /** Colores de texto que soporta Teams. */
    public enum ColorTexto {
        DEFAULT("Default"), ACCENT("Accent"), GOOD("Good"), WARNING("Warning"), ATTENTION("Attention");

        private final String adaptive;

        ColorTexto(String adaptive) {
            this.adaptive = adaptive;
        }

        public String adaptive() {
            return adaptive;
        }
    }

    /** Columnas disponibles para cada alerta. */
    public enum Campo {
        AGENTE("agente", "Agente", 3),
        SKILL("skill", "Skill", 2),
        ID_AGENTE("id_agente", "ID", 1),
        ESTADO("estado", "Estado actual", 2),
        REGLA("regla", "Regla", 2),
        TIEMPO("tiempo", "Tiempo", 1),
        LIMITE("limite", "Límite", 1),
        EXCESO("exceso", "Exceso", 1);

        private final String variable;
        private final String tituloPorDefecto;
        private final int ancho;

        Campo(String variable, String tituloPorDefecto, int ancho) {
            this.variable = variable;
            this.tituloPorDefecto = tituloPorDefecto;
            this.ancho = ancho;
        }

        public String variable() {
            return variable;
        }

        public String tituloPorDefecto() {
            return tituloPorDefecto;
        }

        public int ancho() {
            return ancho;
        }
    }

    public record Columna(Campo campo, String titulo, boolean visible) {
    }

    public static PlantillaTarjeta porDefecto() {
        return new PlantillaTarjeta(
                Modo.VISUAL,
                "⚠️ Agentes excediendo tiempos",
                ColorTexto.ATTENTION,
                "{operacion} · skills: {skills_filtro} · {total_alertas} alerta(s) en este corte · {alertas_dia} en el día · {fecha} {hora} · reporte {origen}",
                "",
                true,
                "Coordinador: {coordinador} ({cantidad}) · Skills: {skills}",
                "Sin coordinador en la planta activa",
                List.of(
                        new Columna(Campo.AGENTE, "Agente", true),
                        new Columna(Campo.SKILL, "Skill", true),
                        new Columna(Campo.REGLA, "Regla", true),
                        new Columna(Campo.TIEMPO, "Tiempo", true),
                        new Columna(Campo.LIMITE, "Límite", true),
                        new Columna(Campo.EXCESO, "Exceso", true),
                        new Columna(Campo.ESTADO, "Estado actual", false),
                        new Columna(Campo.ID_AGENTE, "ID", false)),
                true,
                25,
                "Excel con todas las alertas del día: {archivo}",
                null,
                TITULO_DESCONEXIONES,
                LINEA_DESCONEXION,
                TITULO_SOLO_DESCONEXIONES,
                MAX_DESCONEXIONES,
                TEXTO_MAS_DESCONEXIONES);
    }

    /** Completa valores vacíos con los de por defecto y deja todas las columnas una vez. */
    public PlantillaTarjeta normalizada() {
        PlantillaTarjeta d = porDefecto();
        List<Columna> cols = new ArrayList<>();
        Set<Campo> vistos = EnumSet.noneOf(Campo.class);
        if (columnas != null) {
            for (Columna c : columnas) {
                if (c != null && c.campo() != null && vistos.add(c.campo())) {
                    String t = c.titulo() == null || c.titulo().isBlank() ? c.campo().tituloPorDefecto() : c.titulo().trim();
                    cols.add(new Columna(c.campo(), t, c.visible()));
                }
            }
        }
        for (Campo campo : Campo.values()) {
            if (vistos.add(campo)) {
                cols.add(new Columna(campo, campo.tituloPorDefecto(), false));
            }
        }
        return new PlantillaTarjeta(
                modo == null ? Modo.VISUAL : modo,
                titulo == null ? d.titulo : titulo,
                colorTitulo == null ? d.colorTitulo : colorTitulo,
                subtitulo == null ? "" : subtitulo,
                mensaje == null ? "" : mensaje,
                agruparPorCoordinador,
                encabezadoGrupo == null || encabezadoGrupo.isBlank() ? d.encabezadoGrupo : encabezadoGrupo,
                textoSinCoordinador == null || textoSinCoordinador.isBlank() ? d.textoSinCoordinador : textoSinCoordinador,
                cols,
                resaltarExceso,
                maxFilas < 1 ? d.maxFilas : Math.min(maxFilas, MAX_FILAS_LIMITE),
                piePagina == null ? "" : piePagina,
                jsonAvanzado,
                tituloDesconexiones == null || tituloDesconexiones.isBlank() ? TITULO_DESCONEXIONES : tituloDesconexiones,
                lineaDesconexion == null || lineaDesconexion.isBlank() ? LINEA_DESCONEXION : lineaDesconexion,
                tituloSoloDesconexiones == null || tituloSoloDesconexiones.isBlank() ? TITULO_SOLO_DESCONEXIONES : tituloSoloDesconexiones,
                maxDesconexiones < 1 ? MAX_DESCONEXIONES : Math.min(maxDesconexiones, MAX_DESCONEXIONES_LIMITE),
                textoMasDesconexiones == null || textoMasDesconexiones.isBlank() ? TEXTO_MAS_DESCONEXIONES : textoMasDesconexiones);
    }

    public PlantillaTarjeta conMaxFilas(int filas) {
        return new PlantillaTarjeta(modo, titulo, colorTitulo, subtitulo, mensaje, agruparPorCoordinador,
                encabezadoGrupo, textoSinCoordinador, columnas, resaltarExceso, filas, piePagina, jsonAvanzado,
                tituloDesconexiones, lineaDesconexion, tituloSoloDesconexiones, maxDesconexiones, textoMasDesconexiones);
    }
}
