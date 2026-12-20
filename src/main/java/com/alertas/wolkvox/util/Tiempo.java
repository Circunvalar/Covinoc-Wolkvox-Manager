package com.alertas.wolkvox.util;

import com.fasterxml.jackson.databind.JsonNode;

/** Conversión de tiempos entre segundos y texto. */
public final class Tiempo {

    private Tiempo() {
    }

    /**
     * Interpreta un tiempo tal como lo entrega la API: "HH:MM:SS", "MM:SS" o número de segundos.
     *
     * @return segundos, o -1 si el valor no se puede interpretar
     */
    public static long segundosDesdeApi(String valor) {
        if (valor == null || valor.isBlank()) {
            return -1;
        }
        String v = valor.trim();
        try {
            if (!v.contains(":")) {
                return (long) Double.parseDouble(v);
            }
            long total = 0;
            for (String parte : v.split(":")) {
                total = total * 60 + (long) Double.parseDouble(parte.trim());
            }
            return total;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static long segundosDesdeApi(JsonNode nodo) {
        if (nodo == null || nodo.isNull() || nodo.isMissingNode()) {
            return -1;
        }
        return nodo.isNumber() ? nodo.asLong() : segundosDesdeApi(nodo.asText());
    }

    /**
     * Interpreta un tiempo escrito por una persona: "HH:MM:SS" (ej. 00:15:00) o minutos,
     * enteros o con decimales (ej. 15, 0,5 o 0.5 = 30 segundos).
     *
     * @throws IllegalArgumentException con un mensaje listo para mostrar
     */
    public static long segundosDesdeEntrada(String valor) {
        String v = valor == null ? "" : valor.trim();
        if (v.matches("\\d+([.,]\\d+)?")) {
            return Math.round(Double.parseDouble(v.replace(',', '.')) * 60);
        }
        if (v.matches("\\d{1,3}:\\d{2}:\\d{2}")) {
            String[] p = v.split(":");
            long h = Long.parseLong(p[0]);
            long m = Long.parseLong(p[1]);
            long s = Long.parseLong(p[2]);
            if (m < 60 && s < 60) {
                return h * 3600 + m * 60 + s;
            }
        }
        throw new IllegalArgumentException(
                "'" + v + "' no es un tiempo válido. Escribe minutos (ej. 15 o 0,5) o HH:MM:SS (ej. 00:15:00)");
    }

    /** Formatea segundos como HH:MM:SS (las horas pueden superar 24). */
    public static String formato(long segundos) {
        if (segundos < 0) {
            return "";
        }
        return String.format("%02d:%02d:%02d", segundos / 3600, (segundos % 3600) / 60, segundos % 60);
    }
}
