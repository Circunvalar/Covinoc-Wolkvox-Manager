package com.covinoc.wolkvox.util;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Utilidades de texto. */
public final class Textos {

    private Textos() {
    }

    /** Minúsculas, sin tildes y con espacios simples: para comparar nombres de estados, columnas, etc. */
    public static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        String sinTildes = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return sinTildes.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    public static boolean vacio(String s) {
        return s == null || s.isBlank();
    }

    /** Recorta un texto largo (por ejemplo una respuesta HTTP) para mostrarlo en un mensaje. */
    public static String recortar(String s, int max) {
        if (s == null) {
            return "";
        }
        String limpio = s.replaceAll("\\s+", " ").trim();
        return limpio.length() <= max ? limpio : limpio.substring(0, max) + "…";
    }

    /** Oculta un secreto dejando ver solo los últimos 4 caracteres. */
    public static String enmascarar(String secreto) {
        if (vacio(secreto)) {
            return "(no configurado)";
        }
        String s = secreto.trim();
        return s.length() <= 4 ? "****" : "****" + s.substring(s.length() - 4);
    }

    /**
     * "Ventas, Soporte; Retención" -> [Ventas, Soporte, Retención]. Separa por coma, punto y coma,
     * barra o salto de línea y quita repetidos (sin tildes ni mayúsculas), conservando el orden.
     */
    public static List<String> separarLista(String texto) {
        Map<String, String> unicos = new LinkedHashMap<>();
        if (texto != null) {
            for (String parte : texto.split("[,;|\\n]")) {
                String t = parte.trim();
                if (!t.isEmpty()) {
                    unicos.putIfAbsent(normalizar(t), t);
                }
            }
        }
        return new ArrayList<>(unicos.values());
    }

    /** ¿La colección contiene el texto, comparando sin tildes ni mayúsculas? */
    public static boolean contiene(Collection<String> lista, String buscado) {
        String n = normalizar(buscado);
        return lista.stream().anyMatch(x -> normalizar(x).equals(n));
    }
}
