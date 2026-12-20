package com.covinoc.wolkvox.reporte;

import com.covinoc.wolkvox.error.ArchivoExcelException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.excel.LibroExcel;
import com.covinoc.wolkvox.operacion.Division;
import com.covinoc.wolkvox.persistencia.AlertaDia;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.util.Textos;
import com.covinoc.wolkvox.util.Tiempo;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * Reporte general de una división (ASSET, ACTIVITY o SEP): junta las alertas registradas de todas
 * sus campañas en un rango de días.
 */
@ApplicationScoped
public class ServicioReporteDivision {

    public static final int DIAS_MAXIMOS = 31;

    /** Total de un grupo (campaña, coordinador, estado o día). */
    public record Total(String nombre, int alertas, int agentes) {
    }

    public record ReporteDivision(Division division, LocalDate desde, LocalDate hasta, int campanas, int alertas,
                                  int agentes, List<Total> porCampana, List<Total> porCoordinador,
                                  List<Total> porEstado, List<Total> porDia) {
    }

    public record Archivo(String nombre, byte[] contenido) {
    }

    private record Fila(String campana, AlertaDia a) {
    }

    @Transactional
    public ReporteDivision resumen(Division division, LocalDate desde, LocalDate hasta) {
        List<Fila> filas = filas(division, desde, hasta);
        Set<String> agentes = new HashSet<>();
        filas.forEach(f -> agentes.add(f.campana() + "|" + f.a().idAgente));
        long campanas = Operacion.count("division", division);
        return new ReporteDivision(division, desde, hasta, (int) campanas, filas.size(), agentes.size(),
                agrupar(filas, Fila::campana),
                agrupar(filas, f -> Textos.vacio(f.a().coordinador) ? "(sin coordinador)" : f.a().coordinador),
                agrupar(filas, f -> Textos.vacio(f.a().regla) ? "(sin estado)" : f.a().regla),
                porDia(filas));
    }

    @Transactional
    public Archivo excel(Division division, LocalDate desde, LocalDate hasta) {
        ReporteDivision r = resumen(division, desde, hasta);
        List<Fila> filas = filas(division, desde, hasta);
        try (Workbook libro = new XSSFWorkbook()) {
            CellStyle titulo = libro.createCellStyle();
            Font negrita = libro.createFont();
            negrita.setBold(true);
            titulo.setFont(negrita);

            Sheet resumen = libro.createSheet("Resumen");
            int n = 0;
            n = linea(resumen, n, titulo, "Reporte de alertas " + division + " del " + desde + " al " + hasta);
            n = linea(resumen, n, null, "Campañas: " + r.campanas() + " · Alertas: " + r.alertas() + " · Agentes: " + r.agentes());
            n++;
            n = tabla(resumen, n, titulo, "Campaña", r.porCampana());
            n = tabla(resumen, n, titulo, "Coordinador", r.porCoordinador());
            n = tabla(resumen, n, titulo, "Estado o métrica", r.porEstado());
            tabla(resumen, n, titulo, "Día", r.porDia());
            resumen.setColumnWidth(0, 45 * 256);
            resumen.setColumnWidth(1, 12 * 256);
            resumen.setColumnWidth(2, 12 * 256);

            Sheet detalle = libro.createSheet("Alertas");
            List<String> columnas = List.of("Fecha", "Hora", "Campaña", "Extensión", "Agente", "Coordinador", "Estado",
                    "Tiempo", "Límite", "Skills");
            Row cab = detalle.createRow(0);
            for (int i = 0; i < columnas.size(); i++) {
                cab.createCell(i).setCellValue(columnas.get(i));
                cab.getCell(i).setCellStyle(titulo);
            }
            DateTimeFormatter hora = DateTimeFormatter.ofPattern("HH:mm");
            int i = 1;
            for (Fila f : filas) {
                AlertaDia a = f.a();
                Row row = detalle.createRow(i++);
                row.createCell(0).setCellValue(a.fecha.toString());
                row.createCell(1).setCellValue(a.momento.format(hora));
                row.createCell(2).setCellValue(f.campana());
                row.createCell(3).setCellValue(texto(a.idAgente));
                row.createCell(4).setCellValue(texto(a.agente));
                row.createCell(5).setCellValue(texto(a.coordinador));
                row.createCell(6).setCellValue(texto(a.regla));
                row.createCell(7).setCellValue(Tiempo.formato(a.valorSeg));
                row.createCell(8).setCellValue(Tiempo.formato(a.umbralSeg));
                row.createCell(9).setCellValue(texto(a.skills));
            }
            detalle.createFreezePane(0, 1);
            for (int c = 0; c < columnas.size(); c++) {
                detalle.setColumnWidth(c, (c == 4 || c == 5 || c == 2 ? 30 : 12) * 256);
            }
            String nombre = "alertas_" + division.name().toLowerCase() + "_" + desde + "_a_" + hasta + ".xlsx";
            return new Archivo(nombre, LibroExcel.aBytes(libro));
        } catch (IOException | ArchivoExcelException e) {
            throw new ValidacionException("No se pudo generar el Excel de la división: " + e.getMessage());
        }
    }

    /** Valida el rango: hasta un mes, sin fechas al revés. */
    public static void validarRango(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde)) {
            throw new ValidacionException("La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) >= DIAS_MAXIMOS) {
            throw new ValidacionException("El rango puede ser de máximo " + DIAS_MAXIMOS + " días.");
        }
    }

    private static List<Fila> filas(Division division, LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        List<Operacion> ops = Operacion.list("division", division);
        if (ops.isEmpty()) {
            return List.of();
        }
        Map<Long, String> nombres = new HashMap<>();
        ops.forEach(o -> nombres.put(o.id, o.nombre));
        List<AlertaDia> alertas = AlertaDia.list("operacionId in ?1 and fecha between ?2 and ?3 order by momento",
                List.copyOf(nombres.keySet()), desde, hasta);
        List<Fila> filas = new ArrayList<>(alertas.size());
        alertas.forEach(a -> filas.add(new Fila(nombres.getOrDefault(a.operacionId, "?"), a)));
        return filas;
    }

    private static List<Total> agrupar(List<Fila> filas, Function<Fila, String> clave) {
        Map<String, int[]> alertas = new LinkedHashMap<>();
        Map<String, Set<String>> agentes = new HashMap<>();
        for (Fila f : filas) {
            String k = clave.apply(f);
            alertas.computeIfAbsent(k, x -> new int[1])[0]++;
            agentes.computeIfAbsent(k, x -> new HashSet<>()).add(f.campana() + "|" + f.a().idAgente);
        }
        List<Total> totales = new ArrayList<>();
        alertas.forEach((k, v) -> totales.add(new Total(k, v[0], agentes.get(k).size())));
        totales.sort(Comparator.comparingInt(Total::alertas).reversed().thenComparing(Total::nombre));
        return totales;
    }

    private static List<Total> porDia(List<Fila> filas) {
        Map<String, List<Fila>> dias = new TreeMap<>();
        filas.forEach(f -> dias.computeIfAbsent(f.a().fecha.toString(), k -> new ArrayList<>()).add(f));
        List<Total> totales = new ArrayList<>();
        dias.forEach((d, lista) -> totales.add(new Total(d, lista.size(),
                (int) lista.stream().map(f -> f.campana() + "|" + f.a().idAgente).distinct().count())));
        return totales;
    }

    private static int linea(Sheet hoja, int n, CellStyle estilo, String texto) {
        Row r = hoja.createRow(n);
        r.createCell(0).setCellValue(texto);
        if (estilo != null) {
            r.getCell(0).setCellStyle(estilo);
        }
        return n + 1;
    }

    private static int tabla(Sheet hoja, int n, CellStyle titulo, String nombre, List<Total> totales) {
        Row cab = hoja.createRow(n++);
        cab.createCell(0).setCellValue(nombre);
        cab.createCell(1).setCellValue("Alertas");
        cab.createCell(2).setCellValue("Agentes");
        for (int i = 0; i < 3; i++) {
            cab.getCell(i).setCellStyle(titulo);
        }
        for (Total t : totales) {
            Row r = hoja.createRow(n++);
            r.createCell(0).setCellValue(t.nombre());
            r.createCell(1).setCellValue(t.alertas());
            r.createCell(2).setCellValue(t.agentes());
        }
        return n + 1;
    }

    private static String texto(String s) {
        return s == null ? "" : s;
    }
}
