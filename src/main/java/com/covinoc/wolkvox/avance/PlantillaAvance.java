package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.ColorTexto;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Cómo se ve el mensaje del avance preview en Teams. Se edita desde la página, igual que la
 * tarjeta de las alertas: modo visual (formulario) o avanzado (JSON de Adaptive Card con ${...},
 * $data y $when).
 *
 * @param envio            un solo mensaje con todo, o un mensaje aparte por cada coordinador
 * @param coordinadores    coordinadores que salen en el mensaje; vacío = todos
 * @param bloques          tablas del mensaje, en orden, con sus columnas
 * @param orden            orden de los asesores
 * @param soloPorDebajoDe  si no es null, solo salen los asesores (bases asignadas) con % menor a este
 * @param colores          cómo se colorea el %
 * @param rojoHasta        con colores FIJOS: rojo por debajo de este %
 * @param amarilloHasta    con colores FIJOS: amarillo por debajo de este %; desde aquí, verde
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PlantillaAvance(
        Modo modo,
        String titulo,
        ColorTexto colorTitulo,
        String subtitulo,
        String mensaje,
        Envio envio,
        List<String> coordinadores,
        String lineaCoordinadores,
        String encabezadoCoordinador,
        List<Bloque> bloques,
        Orden orden,
        Integer soloPorDebajoDe,
        Colores colores,
        int rojoHasta,
        int amarilloHasta,
        String piePagina,
        String jsonAvanzado) {

    public enum Envio { UNO, POR_COORDINADOR }

    public enum Orden { COORDINADOR, MENOR_PORCENTAJE, MAYOR_PORCENTAJE, MAS_GESTIONADOS, NOMBRE }

    public enum Colores { RELATIVO, FIJO, NINGUNO }

    /** Columnas posibles de cada tabla: variable de la fila, título y ancho por defecto. */
    public enum TipoBloque {
        CAMPANAS("lista_campanas", "Campañas", List.of(
                new Campo("id", "ID", 2), new Campo("campana", "CAMPAÑA", 5), new Campo("tipo", "TIPO", 4),
                new Campo("cargados", "CARGADOS", 3), new Campo("pendientes", "PENDIENTE", 3),
                new Campo("gestionados", "GESTIONADOS", 3), new Campo("porcentaje", "%", 2))),
        ASESORES("lista_asesores", "Bases asignadas", List.of(
                new Campo("ext", "EXT", 2), new Campo("nombre", "NOMBRE", 6), new Campo("coordinador", "COORDINADOR", 6),
                new Campo("cargados", "CARGADOS", 3), new Campo("pendientes", "PENDIENTE", 3),
                new Campo("gestionados", "GESTIONADOS", 3), new Campo("porcentaje", "%", 2))),
        FREE("lista_free", "Bases free", List.of(
                new Campo("ext", "EXT", 2), new Campo("nombre", "NOMBRE", 6), new Campo("coordinador", "COORDINADOR", 6),
                new Campo("gestionados", "GESTIONADOS", 3), new Campo("participacion", "% DEL TOTAL", 3))),
        COORDINADORES("lista_coordinadores", "Por coordinador", List.of(
                new Campo("coordinador", "COORDINADOR", 6), new Campo("agentes", "AGENTES", 3),
                new Campo("cargados", "CARGADOS", 3), new Campo("pendientes", "PENDIENTE", 3),
                new Campo("gestionados", "GESTIONADOS", 3), new Campo("porcentaje", "%", 2),
                new Campo("gestionados_free", "GEST. FREE", 3)));

        private final String lista;
        private final String tituloPorDefecto;
        private final List<Campo> campos;

        TipoBloque(String lista, String tituloPorDefecto, List<Campo> campos) {
            this.lista = lista;
            this.tituloPorDefecto = tituloPorDefecto;
            this.campos = campos;
        }

        public String lista() {
            return lista;
        }

        public String tituloPorDefecto() {
            return tituloPorDefecto;
        }

        public List<Campo> campos() {
            return campos;
        }

        Campo campo(String variable) {
            return campos.stream().filter(c -> c.variable().equals(variable)).findFirst().orElse(null);
        }
    }

    public record Campo(String variable, String tituloPorDefecto, int ancho) {
        /** Las columnas de % llevan color. */
        public boolean esPorcentaje() {
            return variable.equals("porcentaje") || variable.equals("participacion");
        }
    }

    public record Columna(String campo, String titulo, boolean visible) {
    }

    public record Bloque(TipoBloque tipo, String titulo, boolean visible, List<Columna> columnas) {
    }

    public static PlantillaAvance porDefecto() {
        List<Bloque> bloques = new ArrayList<>();
        // El detalle por asesor va en el Excel del avance: de fábrica, Teams muestra campañas y coordinadores
        for (TipoBloque t : TipoBloque.values()) {
            boolean visible = t == TipoBloque.CAMPANAS || t == TipoBloque.COORDINADORES;
            bloques.add(new Bloque(t, t.tituloPorDefecto(), visible,
                    t.campos().stream().map(c -> new Columna(c.variable(), c.tituloPorDefecto(), true)).toList()));
        }
        return new PlantillaAvance(Modo.VISUAL, "📊 Avance preview", ColorTexto.ACCENT,
                "{operacion} · {fecha} {hora}", "", Envio.UNO, List.of(),
                "Coordinadores: {coordinadores}", "Coordinador: {coordinador}",
                bloques, Orden.COORDINADOR, null, Colores.RELATIVO, 10, 30, "", null);
    }

    /** Completa lo que falte con los valores de fábrica y quita lo que no exista. */
    public PlantillaAvance normalizada() {
        PlantillaAvance d = porDefecto();
        if (bloques == null || bloques.isEmpty()) {
            // Sin tablas (plantilla vieja o incompleta): las de fábrica
            return new PlantillaAvance(modo, titulo, colorTitulo, subtitulo, mensaje, envio, coordinadores, lineaCoordinadores,
                    encabezadoCoordinador, d.bloques, orden, soloPorDebajoDe, colores, rojoHasta, amarilloHasta, piePagina,
                    jsonAvanzado).normalizada();
        }
        boolean sinRangos = rojoHasta == 0 && amarilloHasta == 0;
        List<Bloque> lista = new ArrayList<>();
        Set<TipoBloque> vistos = EnumSet.noneOf(TipoBloque.class);
        if (bloques != null) {
            for (Bloque b : bloques) {
                if (b != null && b.tipo() != null && vistos.add(b.tipo())) {
                    lista.add(new Bloque(b.tipo(), vacio(b.titulo()) ? b.tipo().tituloPorDefecto() : b.titulo().trim(),
                            b.visible(), columnas(b.tipo(), b.columnas())));
                }
            }
        }
        for (TipoBloque t : TipoBloque.values()) {
            if (vistos.add(t)) {
                lista.add(new Bloque(t, t.tituloPorDefecto(), false, columnas(t, null)));
            }
        }
        Set<String> coords = new LinkedHashSet<>();
        if (coordinadores != null) {
            coordinadores.stream().filter(c -> !vacio(c)).map(String::trim).forEach(coords::add);
        }
        return new PlantillaAvance(
                modo == null ? Modo.VISUAL : modo,
                titulo == null ? d.titulo : titulo,
                colorTitulo == null ? d.colorTitulo : colorTitulo,
                subtitulo == null ? d.subtitulo : subtitulo,
                mensaje == null ? "" : mensaje,
                envio == null ? Envio.UNO : envio,
                List.copyOf(coords),
                lineaCoordinadores == null ? d.lineaCoordinadores : lineaCoordinadores,
                vacio(encabezadoCoordinador) ? d.encabezadoCoordinador : encabezadoCoordinador,
                List.copyOf(lista),
                orden == null ? Orden.COORDINADOR : orden,
                soloPorDebajoDe,
                colores == null ? Colores.RELATIVO : colores,
                sinRangos ? d.rojoHasta : rojoHasta,
                sinRangos ? d.amarilloHasta : amarilloHasta,
                piePagina == null ? "" : piePagina,
                jsonAvanzado);
    }

    private static List<Columna> columnas(TipoBloque tipo, List<Columna> dadas) {
        List<Columna> cols = new ArrayList<>();
        Set<String> vistas = new LinkedHashSet<>();
        if (dadas != null) {
            for (Columna c : dadas) {
                Campo campo = c == null ? null : tipo.campo(c.campo());
                if (campo != null && vistas.add(campo.variable())) {
                    cols.add(new Columna(campo.variable(), vacio(c.titulo()) ? campo.tituloPorDefecto() : c.titulo().trim(), c.visible()));
                }
            }
        }
        for (Campo campo : tipo.campos()) {
            if (vistas.add(campo.variable())) {
                cols.add(new Columna(campo.variable(), campo.tituloPorDefecto(), false));
            }
        }
        return List.copyOf(cols);
    }

    private static boolean vacio(String s) {
        return s == null || s.isBlank();
    }
}
