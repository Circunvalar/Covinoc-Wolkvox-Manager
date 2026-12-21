package com.covinoc.wolkvox.excepciones;

import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.TipoRegla;
import com.covinoc.wolkvox.persistencia.ExcepcionDia.Tipo;
import com.covinoc.wolkvox.util.Textos;

import java.util.ArrayList;
import java.util.List;

/**
 * Las excepciones activas de hoy en una operación, listas para aplicar a un reporte.
 * Se busca al agente por su agent_id de Wolkvox.
 */
public record ExcepcionesActivas(List<Excepcion> lista) {

    /** Una excepción activa (sin los datos de auditoría). */
    public record Excepcion(String agenteId, Tipo tipo, String regla, Long nuevoLimiteSeg) {
    }

    /** Resultado de aplicar las excepciones: lo que se alerta y lo que se dejó de alertar. */
    public record Aplicadas(List<Infraccion> alertas, List<Infraccion> exceptuadas) {
    }

    public ExcepcionesActivas {
        lista = lista == null ? List.of() : List.copyOf(lista);
    }

    public static ExcepcionesActivas ninguna() {
        return new ExcepcionesActivas(List.of());
    }

    public boolean vacia() {
        return lista.isEmpty();
    }

    /** Si el agente tiene una excepción "excluir de desconexiones". */
    public boolean excluidoDeDesconexiones(String agenteId) {
        return lista.stream().anyMatch(e -> e.tipo() == Tipo.EXCLUIR_DESCONEXIONES && mismoAgente(e, agenteId));
    }

    /**
     * Quita las alertas exceptuadas. Con "ampliar el límite" la alerta solo sigue si también pasa
     * el nuevo límite, y entonces muestra ese límite.
     */
    public Aplicadas aplicar(List<Infraccion> infracciones) {
        if (lista.isEmpty()) {
            return new Aplicadas(infracciones, List.of());
        }
        List<Infraccion> alertas = new ArrayList<>();
        List<Infraccion> exceptuadas = new ArrayList<>();
        for (Infraccion i : infracciones) {
            Infraccion resultado = i;
            boolean exceptuada = false;
            for (Excepcion e : lista) {
                if (!mismoAgente(e, i.agente().id()) || i.tipo() == TipoRegla.DESCONEXION) {
                    continue;
                }
                switch (e.tipo()) {
                    case EXCLUIR_TIEMPOS -> exceptuada = true;
                    case EXCLUIR_REGLA -> exceptuada |= mismaRegla(e, i);
                    case AMPLIAR_LIMITE -> {
                        if (mismaRegla(e, i) && e.nuevoLimiteSeg() != null) {
                            if (i.valorSeg() <= e.nuevoLimiteSeg()) {
                                exceptuada = true;
                            } else {
                                resultado = new Infraccion(i.agente(), i.tipo(), i.regla(), i.valorSeg(), e.nuevoLimiteSeg(),
                                        i.asignacion(), i.skills());
                            }
                        }
                    }
                    case EXCLUIR_DESCONEXIONES -> {
                        // no afecta las alertas de tiempo
                    }
                }
            }
            (exceptuada ? exceptuadas : alertas).add(exceptuada ? i : resultado);
        }
        return new Aplicadas(alertas, exceptuadas);
    }

    private static boolean mismoAgente(Excepcion e, String agenteId) {
        return agenteId != null && e.agenteId().trim().equals(agenteId.trim());
    }

    private static boolean mismaRegla(Excepcion e, Infraccion i) {
        return e.regla() != null && Textos.normalizar(e.regla()).equals(Textos.normalizar(i.regla()));
    }
}
