package com.covinoc.wolkvox.notificacion;

import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.OrigenReporte;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Lo que necesita un notificador para armar su mensaje.
 *
 * @param operacion     nombre visible de la operación
 * @param infracciones  alertas de este corte, ya cruzadas con la planta activa y filtradas por skill,
 *                      ordenadas de mayor a menor exceso
 * @param excelNombre   nombre del Excel del reporte (puede ser null)
 * @param skillsFiltro  skills seleccionadas en la operación (vacío = todas)
 * @param alertasDia    alertas acumuladas en el día, incluido este corte
 * @param agentesDia    agentes distintos con alerta en el día
 */
public record ResumenAlertas(String operacion, LocalDateTime fecha, OrigenReporte origen,
                             List<Infraccion> infracciones, String excelNombre, List<String> skillsFiltro,
                             int alertasDia, int agentesDia) {

    public ResumenAlertas {
        infracciones = List.copyOf(infracciones);
        skillsFiltro = skillsFiltro == null ? List.of() : List.copyOf(skillsFiltro);
    }

    /** Resumen de un solo corte (sin acumulado ni filtro de skills), p. ej. la vista previa. */
    public ResumenAlertas(String operacion, LocalDateTime fecha, OrigenReporte origen, List<Infraccion> infracciones,
                          String excelNombre) {
        this(operacion, fecha, origen, infracciones, excelNombre, List.of(), infracciones.size(),
                (int) infracciones.stream().map(i -> i.agente().id()).distinct().count());
    }
}
