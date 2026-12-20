package com.covinoc.wolkvox.reporte;

import com.covinoc.wolkvox.dominio.AlertaRegistrada;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.dominio.Infraccion;
import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ReporteExcelException;
import com.covinoc.wolkvox.persistencia.AlertaDia;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Acumulado de alertas del día: cada reporte guarda sus alertas y el Excel y la tarjeta muestran
 * todo lo que va del día, no solo el último corte.
 */
@ApplicationScoped
public class ServicioAcumuladoDia {

    @Inject
    Clock reloj;

    /** Totales de una skill en el día. */
    public record SkillDia(String skill, int alertas, int agentes) {
    }

    /** Resumen del día para la página. */
    public record ResumenDia(LocalDate fecha, int alertas, int agentes, int cortes, List<SkillDia> porSkill) {
    }

    /** Guarda las alertas del corte y devuelve todas las del día (incluidas estas). */
    public List<AlertaRegistrada> registrar(long operacionId, LocalDateTime momento, OrigenReporte origen, String perfil,
                                            List<Infraccion> infracciones) {
        return QuarkusTransaction.requiringNew().call(() -> {
            for (Infraccion i : infracciones) {
                AlertaDia a = new AlertaDia();
                a.operacionId = operacionId;
                a.fecha = momento.toLocalDate();
                a.momento = momento;
                a.origen = origen;
                a.perfil = recortar(perfil, 100);
                a.skills = i.skills().isEmpty() ? null : recortar(i.skillsTexto(), 1000);
                a.idAgente = recortar(i.agente().id(), 50);
                a.agente = recortar(i.agente().nombreVisible(), 200);
                a.estado = recortar(i.agente().estado(), 200);
                a.tipo = i.tipo();
                a.regla = recortar(i.regla(), 200);
                a.valorSeg = i.valorSeg();
                a.umbralSeg = i.umbralSeg();
                Contacto c = i.coordinador().orElse(null);
                a.coordinador = c == null ? null : recortar(c.nombreVisible(), 200);
                a.correoCoordinador = c == null || !c.tieneCorreo() ? null : recortar(c.correo(), 200);
                a.persist();
            }
            return delDiaInterno(operacionId, momento.toLocalDate());
        });
    }

    /** Enlaza las alertas del corte con el reporte que quedó en el historial. */
    public void vincular(long operacionId, LocalDateTime momento, long reporteId) {
        QuarkusTransaction.requiringNew().run(() -> AlertaDia.update(
                "reporteId = ?1 where operacionId = ?2 and momento = ?3 and reporteId is null",
                reporteId, operacionId, momento));
    }

    @Transactional
    public List<AlertaRegistrada> delDia(long operacionId, LocalDate fecha) {
        if (Operacion.findById(operacionId) == null) {
            throw new NoEncontradoException("No existe la operación " + operacionId + ".");
        }
        return delDiaInterno(operacionId, fecha);
    }

    public ResumenDia resumen(long operacionId, LocalDate fecha) {
        return resumir(fecha, delDia(operacionId, fecha));
    }

    static ResumenDia resumir(LocalDate fecha, List<AlertaRegistrada> dia) {
        Set<String> agentes = new HashSet<>();
        Set<LocalDateTime> cortes = new HashSet<>();
        Map<String, String> nombres = new TreeMap<>();
        Map<String, int[]> alertas = new TreeMap<>();
        Map<String, Set<String>> agentesSkill = new TreeMap<>();
        for (AlertaRegistrada a : dia) {
            agentes.add(a.idAgente());
            cortes.add(a.momento());
            List<String> skills = a.skills().isEmpty() ? List.of(GeneradorExcel.SIN_SKILL) : a.skills();
            for (String s : skills) {
                String n = Textos.normalizar(s);
                nombres.putIfAbsent(n, s);
                alertas.computeIfAbsent(n, k -> new int[1])[0]++;
                agentesSkill.computeIfAbsent(n, k -> new HashSet<>()).add(a.idAgente());
            }
        }
        List<SkillDia> porSkill = new ArrayList<>();
        nombres.forEach((n, s) -> porSkill.add(new SkillDia(s, alertas.get(n)[0], agentesSkill.get(n).size())));
        porSkill.sort((a, b) -> Integer.compare(b.alertas(), a.alertas()));
        return new ResumenDia(fecha, dia.size(), agentes.size(), cortes.size(), porSkill);
    }

    /** Excel del acumulado de un día (sin el último corte ni todos los agentes). */
    public ServicioReporte.ArchivoDescarga excel(long operacionId, LocalDate fecha) throws ReporteExcelException {
        List<AlertaRegistrada> dia = delDia(operacionId, fecha);
        String nombre = QuarkusTransaction.requiringNew().call(() -> Operacion.<Operacion>findById(operacionId).nombre);
        byte[] contenido = new GeneradorExcel(false).generar(fecha.atStartOfDay(), null, null, null, dia);
        return new ServicioReporte.ArchivoDescarga(GeneradorExcel.nombreArchivoDia(nombre, fecha), contenido);
    }

    public LocalDate hoy() {
        return LocalDate.now(reloj);
    }

    /** Borra el acumulado anterior a la fecha (lo llama la limpieza nocturna). */
    public long limpiar(LocalDate antesDe) {
        return AlertaDia.delete("fecha < ?1", antesDe);
    }

    private static List<AlertaRegistrada> delDiaInterno(long operacionId, LocalDate fecha) {
        return AlertaDia.delDia(operacionId, fecha).stream().map(a -> new AlertaRegistrada(a.momento, a.origen, a.perfil,
                Textos.separarLista(a.skills), a.idAgente, a.agente, a.estado, a.tipo, a.regla, a.valorSeg, a.umbralSeg,
                a.coordinador, a.correoCoordinador)).toList();
    }

    private static String recortar(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() > max ? s.substring(0, max) : s;
    }
}
