package com.covinoc.wolkvox.reporte;

import com.covinoc.wolkvox.dominio.Agente;
import com.covinoc.wolkvox.dominio.AlertaRegistrada;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.error.ArchivoExcelException;
import com.covinoc.wolkvox.error.ReporteExcelException;
import com.covinoc.wolkvox.excel.EstilosExcel;
import com.covinoc.wolkvox.excel.LibroExcel;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.util.Tiempo;
import com.fasterxml.jackson.databind.JsonNode;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Genera el Excel del reporte (en memoria). Es acumulado: cada corte suma al anterior, así al
 * final del día el Excel tiene todas las alertas del día. Hojas:
 * <ol>
 *   <li>Alertas del día: todas las alertas de todos los cortes del día.</li>
 *   <li>Por skill / Por coordinador / Por agente: resúmenes del día.</li>
 *   <li>Último corte: las alertas de este reporte.</li>
 *   <li>Todos los agentes (opcional): el JSON de Wolkvox del último corte.</li>
 * </ol>
 */
public final class GeneradorExcel {

    private static final DateTimeFormatter ARCHIVO = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter LEGIBLE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    static final String SIN_COORDINADOR = "(sin coordinador en la planta activa)";
    static final String SIN_SKILL = "(sin skill)";

    private final boolean incluirTodos;

    public GeneradorExcel(boolean incluirTodos) {
        this.incluirTodos = incluirTodos;
    }

    /** Nombre sugerido del archivo, ej. alertas_ventas_20261019_151500.xlsx */
    public static String nombreArchivo(String operacion, LocalDateTime fecha) {
        return "alertas_" + limpio(operacion) + "_" + fecha.format(ARCHIVO) + ".xlsx";
    }

    /** Nombre del acumulado del día, ej. alertas_dia_ventas_20261019.xlsx */
    public static String nombreArchivoDia(String operacion, LocalDate fecha) {
        return "alertas_dia_" + limpio(operacion) + "_" + fecha.format(DIA) + ".xlsx";
    }

    private static String limpio(String operacion) {
        String limpio = Textos.normalizar(operacion).replaceAll("[^a-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return limpio.isEmpty() ? "operacion" : limpio;
    }

    /**
     * @param corte alertas de este reporte (null si solo se quiere el acumulado del día)
     * @param dia   todas las alertas del día, incluidas las de este corte
     */
    public byte[] generar(LocalDateTime fecha, List<Infraccion> corte, List<Agente> agentes, PlantaActiva planta,
                          List<AlertaRegistrada> dia) throws ReporteExcelException {
        try (Workbook libro = new XSSFWorkbook()) {
            EstilosExcel estilos = new EstilosExcel(libro);
            hojaDia(libro, estilos, dia);
            hojaPorSkill(libro, estilos, dia);
            hojaPorCoordinador(libro, estilos, dia);
            hojaPorAgente(libro, estilos, dia);
            if (corte != null) {
                hojaCorte(libro, estilos, fecha, corte);
            }
            if (incluirTodos && agentes != null && planta != null) {
                hojaTodos(libro, estilos, agentes, planta);
            }
            return LibroExcel.aBytes(libro);
        } catch (ArchivoExcelException e) {
            throw new ReporteExcelException(e.getMessage(), e);
        } catch (IOException | RuntimeException e) {
            throw new ReporteExcelException("No se pudo generar el Excel del reporte: " + e.getMessage(), e);
        }
    }

    private void hojaDia(Workbook libro, EstilosExcel estilos, List<AlertaRegistrada> dia) {
        Sheet hoja = libro.createSheet("Alertas del día");
        String[] columnas = {"Hora corte", "Skills", "ID agente", "Agente", "Estado", "Tipo regla", "Regla",
                "Tiempo", "Límite", "Exceso", "Exceso (min)", "Coordinador", "Correo coordinador", "Reporte", "Perfil"};
        EstilosExcel.encabezados(hoja, 0, estilos.encabezado, columnas);
        int r = 1;
        for (AlertaRegistrada a : dia) {
            Row fila = hoja.createRow(r++);
            fila.createCell(0).setCellValue(a.momento().format(LEGIBLE));
            fila.createCell(1).setCellValue(skills(a.skills()));
            fila.createCell(2).setCellValue(a.idAgente());
            fila.createCell(3).setCellValue(a.agenteVisible());
            fila.createCell(4).setCellValue(nulo(a.estado()));
            fila.createCell(5).setCellValue(a.tipo().etiqueta());
            fila.createCell(6).setCellValue(a.regla());
            fila.createCell(7).setCellValue(Tiempo.formato(a.valorSeg()));
            fila.createCell(8).setCellValue(Tiempo.formato(a.umbralSeg()));
            Cell exceso = fila.createCell(9);
            exceso.setCellValue(Tiempo.formato(a.excesoSeg()));
            exceso.setCellStyle(estilos.alerta);
            fila.createCell(10).setCellValue(Math.round(a.excesoSeg() / 6.0) / 10.0);
            fila.createCell(11).setCellValue(a.coordinador() == null ? SIN_COORDINADOR : a.coordinador());
            fila.createCell(12).setCellValue(nulo(a.correoCoordinador()));
            fila.createCell(13).setCellValue(a.origen().etiqueta());
            fila.createCell(14).setCellValue(nulo(a.perfil()));
        }
        if (dia.isEmpty()) {
            hoja.createRow(1).createCell(0).setCellValue("Hoy no hay alertas todavía.");
        } else {
            hoja.setAutoFilter(new CellRangeAddress(0, r - 1, 0, columnas.length - 1));
        }
        terminar(hoja, columnas.length);
    }

    private void hojaPorSkill(Workbook libro, EstilosExcel estilos, List<AlertaRegistrada> dia) {
        Map<String, Resumen> grupos = new TreeMap<>();
        for (AlertaRegistrada a : dia) {
            List<String> skills = a.skills().isEmpty() ? List.of(SIN_SKILL) : a.skills();
            for (String s : skills) {
                grupos.computeIfAbsent(Textos.normalizar(s), k -> new Resumen(s)).agregar(a);
            }
        }
        Sheet hoja = libro.createSheet("Por skill");
        String[] columnas = {"Skill", "Agentes con alerta", "Alertas", "Mayor exceso", "Primera", "Última"};
        EstilosExcel.encabezados(hoja, 0, estilos.encabezado, columnas);
        escribirResumenes(hoja, grupos.values());
        terminar(hoja, columnas.length);
    }

    private void hojaPorCoordinador(Workbook libro, EstilosExcel estilos, List<AlertaRegistrada> dia) {
        Map<String, Resumen> grupos = agrupar(dia, a -> a.coordinador() == null ? SIN_COORDINADOR : a.coordinador());
        Sheet hoja = libro.createSheet("Por coordinador");
        String[] columnas = {"Coordinador", "Agentes con alerta", "Alertas", "Mayor exceso", "Primera", "Última"};
        EstilosExcel.encabezados(hoja, 0, estilos.encabezado, columnas);
        escribirResumenes(hoja, grupos.values());
        terminar(hoja, columnas.length);
    }

    private void hojaPorAgente(Workbook libro, EstilosExcel estilos, List<AlertaRegistrada> dia) {
        Map<String, List<AlertaRegistrada>> porAgente = new LinkedHashMap<>();
        dia.forEach(a -> porAgente.computeIfAbsent(a.idAgente(), k -> new ArrayList<>()).add(a));
        Sheet hoja = libro.createSheet("Por agente");
        String[] columnas = {"ID agente", "Agente", "Skills", "Coordinador", "Alertas", "Reglas excedidas",
                "Mayor exceso", "Primera", "Última"};
        EstilosExcel.encabezados(hoja, 0, estilos.encabezado, columnas);
        List<List<AlertaRegistrada>> ordenados = new ArrayList<>(porAgente.values());
        ordenados.sort(Comparator.comparingInt((List<AlertaRegistrada> l) -> l.size()).reversed());
        int r = 1;
        for (List<AlertaRegistrada> lista : ordenados) {
            AlertaRegistrada ultima = lista.get(lista.size() - 1);
            Set<String> skills = new LinkedHashSet<>();
            Set<String> reglas = new LinkedHashSet<>();
            lista.forEach(a -> {
                skills.addAll(a.skills());
                reglas.add(a.regla());
            });
            Row fila = hoja.createRow(r++);
            fila.createCell(0).setCellValue(ultima.idAgente());
            fila.createCell(1).setCellValue(ultima.agenteVisible());
            fila.createCell(2).setCellValue(skills(new ArrayList<>(skills)));
            fila.createCell(3).setCellValue(ultima.coordinador() == null ? SIN_COORDINADOR : ultima.coordinador());
            fila.createCell(4).setCellValue(lista.size());
            fila.createCell(5).setCellValue(String.join(", ", reglas));
            fila.createCell(6).setCellValue(Tiempo.formato(lista.stream().mapToLong(AlertaRegistrada::excesoSeg).max().orElse(0)));
            fila.createCell(7).setCellValue(lista.get(0).momento().format(HORA));
            fila.createCell(8).setCellValue(ultima.momento().format(HORA));
        }
        terminar(hoja, columnas.length);
    }

    private void hojaCorte(Workbook libro, EstilosExcel estilos, LocalDateTime fecha, List<Infraccion> infracciones) {
        Sheet hoja = libro.createSheet("Último corte");
        String[] columnas = {"Fecha consulta", "Skills", "ID agente", "Agente", "Estado actual", "Tipo regla", "Regla",
                "Tiempo actual", "Límite", "Exceso", "Exceso (min)", "Coordinador", "Correo coordinador"};
        EstilosExcel.encabezados(hoja, 0, estilos.encabezado, columnas);

        int r = 1;
        for (Infraccion i : infracciones) {
            Row fila = hoja.createRow(r++);
            Contacto coord = i.coordinador().orElse(new Contacto(SIN_COORDINADOR, ""));
            fila.createCell(0).setCellValue(fecha.format(LEGIBLE));
            fila.createCell(1).setCellValue(skills(i.skills()));
            fila.createCell(2).setCellValue(i.agente().id());
            fila.createCell(3).setCellValue(i.agente().nombreVisible());
            fila.createCell(4).setCellValue(i.agente().estado());
            fila.createCell(5).setCellValue(i.tipo().etiqueta());
            fila.createCell(6).setCellValue(i.regla());
            fila.createCell(7).setCellValue(Tiempo.formato(i.valorSeg()));
            fila.createCell(8).setCellValue(Tiempo.formato(i.umbralSeg()));
            Cell exceso = fila.createCell(9);
            exceso.setCellValue(Tiempo.formato(i.excesoSeg()));
            exceso.setCellStyle(estilos.alerta);
            fila.createCell(10).setCellValue(Math.round(i.excesoSeg() / 6.0) / 10.0);
            fila.createCell(11).setCellValue(coord.nombreVisible());
            fila.createCell(12).setCellValue(coord.correo());
        }
        if (infracciones.isEmpty()) {
            hoja.createRow(1).createCell(0).setCellValue("En este corte ningún agente excede los tiempos configurados.");
        } else {
            hoja.setAutoFilter(new CellRangeAddress(0, r - 1, 0, columnas.length - 1));
        }
        terminar(hoja, columnas.length);
    }

    private void hojaTodos(Workbook libro, EstilosExcel estilos, List<Agente> agentes, PlantaActiva planta) {
        Set<String> campos = new LinkedHashSet<>();
        agentes.forEach(a -> a.datos().fieldNames().forEachRemaining(campos::add));
        List<String> columnas = new ArrayList<>(campos);
        columnas.add("Coordinador");

        Sheet hoja = libro.createSheet("Todos los agentes");
        EstilosExcel.encabezados(hoja, 0, estilos.encabezado, columnas.toArray(String[]::new));
        int r = 1;
        for (Agente a : agentes) {
            Row fila = hoja.createRow(r++);
            for (int c = 0; c < columnas.size() - 1; c++) {
                JsonNode v = a.datos().get(columnas.get(c));
                if (v == null || v.isNull()) {
                    continue;
                }
                if (v.isNumber()) {
                    fila.createCell(c).setCellValue(v.asDouble());
                } else {
                    fila.createCell(c).setCellValue(v.isValueNode() ? v.asText() : v.toString());
                }
            }
            fila.createCell(columnas.size() - 1).setCellValue(planta.buscar(a)
                    .map(asig -> asig.coordinador().nombreVisible()).orElse(SIN_COORDINADOR));
        }
        if (!agentes.isEmpty()) {
            hoja.setAutoFilter(new CellRangeAddress(0, r - 1, 0, columnas.size() - 1));
        }
        terminar(hoja, columnas.size());
    }

    private static Map<String, Resumen> agrupar(List<AlertaRegistrada> dia, Function<AlertaRegistrada, String> clave) {
        Map<String, Resumen> grupos = new TreeMap<>();
        for (AlertaRegistrada a : dia) {
            String nombre = clave.apply(a);
            grupos.computeIfAbsent(Textos.normalizar(nombre), k -> new Resumen(nombre)).agregar(a);
        }
        return grupos;
    }

    private static void escribirResumenes(Sheet hoja, Iterable<Resumen> resumenes) {
        int r = 1;
        for (Resumen res : resumenes) {
            Row fila = hoja.createRow(r++);
            fila.createCell(0).setCellValue(res.nombre);
            fila.createCell(1).setCellValue(res.agentes.size());
            fila.createCell(2).setCellValue(res.alertas);
            fila.createCell(3).setCellValue(Tiempo.formato(res.mayorExceso));
            fila.createCell(4).setCellValue(res.primera.format(HORA));
            fila.createCell(5).setCellValue(res.ultima.format(HORA));
        }
    }

    private static String skills(List<String> skills) {
        return skills.isEmpty() ? SIN_SKILL : String.join(", ", skills);
    }

    private static String nulo(String s) {
        return s == null ? "" : s;
    }

    private static void terminar(Sheet hoja, int columnas) {
        hoja.createFreezePane(0, 1);
        for (int c = 0; c < columnas; c++) {
            hoja.autoSizeColumn(c);
            hoja.setColumnWidth(c, Math.min(hoja.getColumnWidth(c) + 512, 60 * 256));
        }
    }

    /** Totales de un grupo (skill o coordinador) en el día. */
    private static final class Resumen {
        final String nombre;
        final Set<String> agentes = new LinkedHashSet<>();
        int alertas;
        long mayorExceso;
        LocalDateTime primera;
        LocalDateTime ultima;

        Resumen(String nombre) {
            this.nombre = nombre;
        }

        void agregar(AlertaRegistrada a) {
            agentes.add(a.idAgente());
            alertas++;
            mayorExceso = Math.max(mayorExceso, a.excesoSeg());
            primera = primera == null || a.momento().isBefore(primera) ? a.momento() : primera;
            ultima = ultima == null || a.momento().isAfter(ultima) ? a.momento() : ultima;
        }
    }
}
