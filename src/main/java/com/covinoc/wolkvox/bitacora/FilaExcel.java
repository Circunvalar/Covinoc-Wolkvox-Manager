package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.util.Textos;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Una fila de la bitácora como texto, en el orden de {@link #ENCABEZADO}. */
public record FilaExcel(List<String> valores) {

    public static final List<String> ENCABEZADO = List.of("FECHA", "HORA INICIO", "HORA FINAL", "ID_CAMPAÑA", "NOMBRE DE LISTA",
            "CAMPAÑA", "ESTRATEGIA", "JEFE", "REGISTROS CARGADOS", "TOTAL GESTIONADO", "ESTRATEGIA MARCACION", "% GESTIÓN",
            "DESCARGA INFORME", "TRONCAL", "OBSERVACION", "REMARCACIONES");

    static final int FECHA = 0;
    static final int HORA_INICIO = 1;
    static final int HORA_FINAL = 2;
    static final int ID = 3;
    static final int LISTA = 4;
    static final int REGISTROS = 8;
    static final int GESTIONADO = 9;
    static final int PORCENTAJE = 11;
    static final int DESCARGA = 12;
    static final int REMARCACIONES = 15;

    static final DateTimeFormatter DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public FilaExcel {
        List<String> v = new ArrayList<>(valores.size() >= ENCABEZADO.size() ? valores.subList(0, ENCABEZADO.size()) : valores);
        while (v.size() < ENCABEZADO.size()) {
            v.add("");
        }
        valores = v.stream().map(s -> s == null ? "" : s.trim()).toList();
    }

    /** FECHA|ID_CAMPAÑA|NOMBRE DE LISTA normalizados: la misma base en la manual y en la app. */
    public String clave() {
        return Textos.normalizar(valores.get(FECHA)) + "|" + Textos.normalizar(valores.get(ID)) + "|"
                + Textos.normalizar(valores.get(LISTA));
    }

    public static FilaExcel desdeApp(FilaBitacora f, String observacion, LocalDateTime ahora) {
        String porcentaje = "";
        if (f.totalGestionado != null && f.registrosCargados > 0) {
            porcentaje = Math.round(f.totalGestionado * 100.0 / f.registrosCargados) + "%";
        }
        String descarga = f.descargaInforme == null ? "" : f.descargaInforme;
        if (descarga.isEmpty() && pasoLaHora(f.fecha, f.horaFinal, ahora)) {
            descarga = "PDT";
        }
        return new FilaExcel(List.of(
                f.fecha.format(DIA),
                hora(f.horaInicio),
                hora(f.horaFinal),
                nulo(f.campaignId),
                nulo(f.nombreLista),
                nulo(f.nombreCampana),
                "NUEVA",
                "",
                String.valueOf(f.registrosCargados),
                f.totalGestionado == null ? "" : String.valueOf(f.totalGestionado),
                nulo(f.estrategiaMarcacion),
                porcentaje,
                descarga,
                nulo(f.troncal),
                nulo(observacion),
                String.valueOf(f.remarcaciones)));
    }

    static boolean pasoLaHora(LocalDate dia, String horaFinal, LocalDateTime ahora) {
        try {
            return ahora.isAfter(dia.atTime(LocalTime.parse(horaFinal)));
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** "10:00" → "10:AM", "17:30" → "5:30PM", como se escribe en la bitácora. */
    static String hora(String hhmm) {
        try {
            LocalTime t = LocalTime.parse(hhmm);
            int h = t.getHour() % 12 == 0 ? 12 : t.getHour() % 12;
            String sufijo = t.getHour() < 12 ? "AM" : "PM";
            return t.getMinute() == 0 ? h + ":" + sufijo : h + ":" + String.format("%02d", t.getMinute()) + sufijo;
        } catch (RuntimeException e) {
            return nulo(hhmm);
        }
    }

    /** Minutos desde medianoche de "10:AM", "5:30PM", "10:00" o "10:30 a. m."; -1 si no se entiende. */
    static int minutos(String hora) {
        String s = hora == null ? "" : hora.toUpperCase().replace(".", "").replace(" ", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2})(?::(\\d{2})?)?(AM|PM)?$").matcher(s);
        if (!m.matches()) {
            return -1;
        }
        int h = Integer.parseInt(m.group(1));
        int min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
        if ("PM".equals(m.group(3)) && h < 12) {
            h += 12;
        } else if ("AM".equals(m.group(3)) && h == 12) {
            h = 0;
        }
        return h > 23 || min > 59 ? -1 : h * 60 + min;
    }

    private static String nulo(String s) {
        return s == null ? "" : s;
    }
}
