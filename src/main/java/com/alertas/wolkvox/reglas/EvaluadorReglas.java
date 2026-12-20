package com.alertas.wolkvox.reglas;

import com.alertas.wolkvox.dominio.Agente;
import com.alertas.wolkvox.dominio.Infraccion;
import com.alertas.wolkvox.dominio.TipoRegla;
import com.alertas.wolkvox.util.Textos;
import com.alertas.wolkvox.util.Tiempo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Compara cada agente contra las reglas y devuelve quién se pasó, de mayor a menor exceso. */
public final class EvaluadorReglas {

    public List<Infraccion> evaluar(List<Agente> agentes, ReglasTiempo reglas) {
        List<Infraccion> resultado = new ArrayList<>();
        for (Agente agente : agentes) {
            evaluarEstado(agente, reglas.estados(), resultado);
            evaluarMetricas(agente, reglas.metricas(), resultado);
        }
        resultado.sort(Comparator.comparingLong(Infraccion::excesoSeg).reversed());
        return resultado;
    }

    private static void evaluarEstado(Agente agente, Map<String, Long> umbrales, List<Infraccion> resultado) {
        if (agente.segundosEnEstado() < 0) {
            return;
        }
        String estado = Textos.normalizar(agente.estado());
        for (Map.Entry<String, Long> umbral : umbrales.entrySet()) {
            if (Textos.normalizar(umbral.getKey()).equals(estado) && agente.segundosEnEstado() > umbral.getValue()) {
                resultado.add(new Infraccion(agente, TipoRegla.ESTADO, umbral.getKey(),
                        agente.segundosEnEstado(), umbral.getValue(), null));
            }
        }
    }

    private static void evaluarMetricas(Agente agente, Map<String, Long> umbrales, List<Infraccion> resultado) {
        for (Map.Entry<String, Long> umbral : umbrales.entrySet()) {
            long valor = Tiempo.segundosDesdeApi(agente.datos().get(umbral.getKey()));
            if (valor > umbral.getValue()) {
                resultado.add(new Infraccion(agente, TipoRegla.METRICA, umbral.getKey(), valor, umbral.getValue(), null));
            }
        }
    }
}
