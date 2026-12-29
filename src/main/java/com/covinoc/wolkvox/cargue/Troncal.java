package com.covinoc.wolkvox.cargue;

import java.util.Set;
import java.util.TreeSet;

/**
 * Troncal de una base: el prefijo que va antes del número de Colombia (últimos 10 dígitos: celular
 * empieza por 3, fijo por 60). Una base se carga solo si todos sus números tienen el mismo prefijo.
 */
public final class Troncal {

    private Troncal() {
    }

    /**
     * @param prefijos     prefijos distintos encontrados
     * @param sinPrefijo   números de 10 dígitos sin prefijo
     * @param noReconocidos números que no terminan en un celular o fijo de Colombia (solo aviso)
     */
    public record Resultado(Set<String> prefijos, int sinPrefijo, int noReconocidos) {
        public boolean unica() {
            return prefijos.size() == 1 && sinPrefijo == 0;
        }

        public String texto() {
            return String.join(" / ", prefijos);
        }
    }

    /** Acumula teléfonos de a uno (para no guardar la base en memoria). */
    public static final class Acumulador {
        private final Set<String> prefijos = new TreeSet<>();
        private int sinPrefijo;
        private int noReconocidos;

        public void agregar(String telefono) {
            if (telefono == null) {
                return;
            }
            String d = telefono.replaceAll("\\D", "");
            if (d.isEmpty() || d.chars().allMatch(c -> c == '0')) {
                return; // vacío o "0": sin teléfono
            }
            if (d.length() < 10) {
                noReconocidos++;
                return;
            }
            String numero = d.substring(d.length() - 10);
            if (!numero.startsWith("3") && !numero.startsWith("60")) {
                noReconocidos++;
                return;
            }
            String prefijo = d.substring(0, d.length() - 10);
            if (prefijo.isEmpty()) {
                sinPrefijo++;
            } else {
                prefijos.add(prefijo);
            }
        }

        public Resultado resultado() {
            return new Resultado(java.util.Collections.unmodifiableSet(new TreeSet<>(prefijos)), sinPrefijo, noReconocidos);
        }
    }

    public static Resultado analizar(Iterable<String> telefonos) {
        Acumulador a = new Acumulador();
        telefonos.forEach(a::agregar);
        return a.resultado();
    }
}
