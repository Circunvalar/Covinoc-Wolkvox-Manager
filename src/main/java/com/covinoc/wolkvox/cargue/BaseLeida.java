package com.covinoc.wolkvox.cargue;

import java.util.List;

/**
 * Resultado de validar una base: registros, problemas (cada uno bloquea el cargue) y troncal.
 * Se carga solo sin problemas, con registros y con una sola troncal.
 */
public record BaseLeida(String archivo, FormatoBase formato, int registros, List<Problema> problemas, int problemasOmitidos,
                        Troncal.Resultado troncal) {

    public record Problema(int linea, String motivo) {
    }

    public BaseLeida {
        problemas = List.copyOf(problemas);
    }

    public boolean cargable() {
        return problemas.isEmpty() && registros > 0 && troncal.unica();
    }

    /** Motivos por los que no se puede cargar, para mostrar (sin datos de clientes). */
    public List<String> motivos() {
        java.util.ArrayList<String> m = new java.util.ArrayList<>();
        problemas.forEach(p -> m.add((p.linea() > 0 ? "Línea " + p.linea() + ": " : "") + p.motivo()));
        if (problemasOmitidos > 0) {
            m.add("… y " + problemasOmitidos + " problema(s) más.");
        }
        if (problemas.isEmpty() && registros == 0) {
            m.add("La base no tiene registros.");
        }
        if (troncal.prefijos().size() > 1) {
            m.add("Tiene " + troncal.prefijos().size() + " troncales (" + troncal.texto() + "): debe tener una sola.");
        }
        if (troncal.sinPrefijo() > 0) {
            m.add(troncal.sinPrefijo() + " número(s) sin prefijo de troncal.");
        }
        if (problemas.isEmpty() && registros > 0 && troncal.prefijos().isEmpty() && troncal.sinPrefijo() == 0) {
            m.add("No se encontró ningún teléfono para saber la troncal.");
        }
        return m;
    }
}
