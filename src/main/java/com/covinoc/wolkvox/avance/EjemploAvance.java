package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.planta.PlantaActiva;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Avance de ejemplo (datos inventados) para la vista previa y el botón "Enviar prueba". */
final class EjemploAvance {

    private EjemploAvance() {
    }

    /** {@code conCorreos}: false en la prueba, para no etiquetar a nadie. */
    static InformeAvance informe(String operacion, LocalDateTime fecha, boolean conCorreos) {
        return informe(operacion, fecha, conCorreos, List.of());
    }

    /**
     * Con los coordinadores de la operación (los elegidos primero), para que elegir coordinadores
     * se note en la vista previa. Los asesores y las cifras son inventados.
     */
    static InformeAvance informe(String operacion, LocalDateTime fecha, boolean conCorreos, List<Contacto> coordinadores) {
        Contacto laura = coordinador(coordinadores, 0, "Laura Martínez", "laura.martinez@empresa.com", conCorreos);
        Contacto jorge = coordinador(coordinadores, 1, "Jorge Ramírez", "jorge.ramirez@empresa.com", conCorreos);
        PlantaActiva planta = new PlantaActiva(List.of(
                new Asignacion("1001", "Ana Gómez", laura, List.of()),
                new Asignacion("1002", "Luis Pérez", laura, List.of()),
                new Asignacion("1003", "María Rojas", jorge, List.of()),
                new Asignacion("1004", "Pedro Díaz", jorge, List.of()),
                new Asignacion("1005", "Sofía Torres", jorge, List.of())), List.of());
        ConteoCampana asignada = new ConteoCampana("1021", "Cobranza Norte", true, true, 180, 77,
                Map.of("1001", 40, "1002", 45, "1003", 35, "1004", 30, "1006", 30),
                Map.of("1001", 30, "1002", 5, "1003", 20, "1004", 12, "1006", 10));
        ConteoCampana free = new ConteoCampana("1022", "Recupera Free", false, false, 120, 48,
                Map.of("1001", 12, "1003", 20, "1005", 16),
                Map.of("1001", 12, "1003", 20, "1005", 16));
        return InformeAvance.construir(operacion, fecha, List.of(asignada, free), planta);
    }

    private static Contacto coordinador(List<Contacto> lista, int i, String nombre, String correo, boolean conCorreos) {
        Contacto c = i < lista.size() ? lista.get(i) : new Contacto(nombre, correo);
        return new Contacto(c.nombreVisible(), conCorreos ? c.correo() : "");
    }
}
