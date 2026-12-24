package com.covinoc.wolkvox.exportes;

import java.util.HashMap;
import java.util.Map;

/**
 * Descripción de cada código de actividad, para DESC1 y DESC2 de los exportes. Viene de Wolkvox
 * (information.php?api=activity_codes), separada por grupo: cod_act1 (COD01) y cod_act2 (COD02).
 * Si un código no aparece, se busca en el archivo de respaldo codigos-actividad.csv.
 */
public record CodigosActividad(Map<String, String> grupo1, Map<String, String> grupo2, Map<String, String> todos) {

    public CodigosActividad {
        grupo1 = Map.copyOf(grupo1);
        grupo2 = Map.copyOf(grupo2);
        todos = Map.copyOf(todos);
    }

    /** Solo el archivo de respaldo (cuando Wolkvox no respondió). */
    public static CodigosActividad respaldo() {
        return new CodigosActividad(Map.of(), Map.of(), Map.of());
    }

    public int tamano() {
        return todos.size();
    }

    /** grupo 1 = COD01/DESC1, grupo 2 = COD02/DESC2. */
    public String descripcion(String codigo, int grupo) {
        String c = codigo.strip();
        String d = (grupo == 1 ? grupo1 : grupo2).get(c);
        if (d == null) {
            d = todos.get(c);
        }
        return d != null ? d : ConversionExporte.CODIGOS_ACTIVIDAD.get(c);
    }

    /** Arma la tabla desde las filas de Wolkvox: código, descripción y grupo ("cod_act1"/"cod_act2"). */
    public static CodigosActividad de(Iterable<String[]> filas) {
        Map<String, String> g1 = new HashMap<>();
        Map<String, String> g2 = new HashMap<>();
        Map<String, String> todos = new HashMap<>();
        for (String[] f : filas) {
            String codigo = f[0].strip();
            String descripcion = f[1].strip();
            if (codigo.isEmpty() || descripcion.isEmpty()) {
                continue;
            }
            String grupo = f[2].strip().toLowerCase();
            if (grupo.endsWith("2")) {
                g2.put(codigo, descripcion);
            } else if (grupo.endsWith("1")) {
                g1.put(codigo, descripcion);
            }
            todos.putIfAbsent(codigo, descripcion);
        }
        return new CodigosActividad(g1, g2, todos);
    }
}
