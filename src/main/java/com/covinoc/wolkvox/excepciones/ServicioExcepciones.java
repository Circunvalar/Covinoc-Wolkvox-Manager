package com.covinoc.wolkvox.excepciones;

import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.ExcepcionDia;
import com.covinoc.wolkvox.persistencia.ExcepcionDia.Tipo;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.util.Textos;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Excepciones del día (RF-ALE-20 a RF-ALE-23). Valen solo en la fecha en que se crean: al día
 * siguiente ninguna se aplica y la lista empieza vacía.
 */
@ApplicationScoped
public class ServicioExcepciones {

    /** Lo que manda la página para crear una excepción. */
    public record NuevaExcepcion(String agenteId, String agenteNombre, Tipo tipo, String regla,
                                 Integer nuevoLimiteMinutos, String motivo) {
    }

    /** Excepción como la ve la página. */
    public record VistaExcepcion(long id, String agenteId, String agenteNombre, Tipo tipo, String regla,
                                 Long nuevoLimiteSeg, String motivo, String creadaPor, LocalDateTime creadaEn,
                                 boolean activa, String desactivadaPor, LocalDateTime desactivadaEn, Long desconexionId) {
    }

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    public List<VistaExcepcion> deHoy(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            existe(operacionId);
            return ExcepcionDia.delDia(operacionId, LocalDate.now(reloj)).stream().map(ServicioExcepciones::vista).toList();
        });
    }

    /** Las activas de hoy, para aplicarlas en un reporte. */
    public ExcepcionesActivas activas(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> new ExcepcionesActivas(
                ExcepcionDia.delDia(operacionId, LocalDate.now(reloj)).stream().filter(e -> e.activa)
                        .map(e -> new ExcepcionesActivas.Excepcion(e.agenteId, e.tipo, e.regla, e.nuevoLimiteSeg)).toList()));
    }

    public VistaExcepcion crear(long operacionId, NuevaExcepcion n) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            existe(operacionId);
            ExcepcionDia e = guardar(operacionId, validar(n), null);
            return vista(e);
        });
    }

    /** Crea la excepción "excluir de desconexiones" al aprobar una desconexión (en la transacción que llama). */
    public ExcepcionDia desdeDesconexion(long operacionId, String agenteId, String agenteNombre, String motivo, long desconexionId) {
        return guardar(operacionId, validar(new NuevaExcepcion(agenteId, agenteNombre, Tipo.EXCLUIR_DESCONEXIONES,
                null, null, motivo)), desconexionId);
    }

    public VistaExcepcion desactivar(long operacionId, long excepcionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            ExcepcionDia e = ExcepcionDia.findById(excepcionId);
            if (e == null || !e.operacionId.equals(operacionId) || !e.fecha.equals(LocalDate.now(reloj))) {
                throw new NoEncontradoException("Esa excepción no está entre las de hoy de esta operación.");
            }
            if (e.activa) {
                e.activa = false;
                e.desactivadaPor = auditoria.usuario();
                e.desactivadaEn = LocalDateTime.now(reloj);
                auditoria.registrar("desactivar-excepcion", "operacion=" + operacionId + " excepcion=" + e.id
                        + " agente=" + e.agenteId + " tipo=" + e.tipo);
            }
            return vista(e);
        });
    }

    private ExcepcionDia guardar(long operacionId, NuevaExcepcion n, Long desconexionId) {
        ExcepcionDia e = new ExcepcionDia();
        e.operacionId = operacionId;
        e.fecha = LocalDate.now(reloj);
        e.agenteId = n.agenteId();
        e.agenteNombre = n.agenteNombre();
        e.tipo = n.tipo();
        e.regla = n.regla();
        e.nuevoLimiteSeg = n.nuevoLimiteMinutos() == null ? null : n.nuevoLimiteMinutos() * 60L;
        e.motivo = n.motivo();
        e.creadaPor = auditoria.usuario();
        e.creadaEn = LocalDateTime.now(reloj);
        e.activa = true;
        e.desconexionId = desconexionId;
        e.persist();
        auditoria.registrar("crear-excepcion", "operacion=" + operacionId + " excepcion=" + e.id + " agente=" + e.agenteId
                + " tipo=" + e.tipo + (e.regla == null ? "" : " regla=" + e.regla)
                + (e.nuevoLimiteSeg == null ? "" : " limite_seg=" + e.nuevoLimiteSeg)
                + (desconexionId == null ? "" : " desconexion=" + desconexionId)
                + " motivo=" + Textos.recortar(e.motivo, 200));
        return e;
    }

    static NuevaExcepcion validar(NuevaExcepcion n) {
        if (n == null) {
            throw new ValidacionException("Faltan los datos de la excepción.");
        }
        List<String> errores = new ArrayList<>();
        String agente = n.agenteId() == null ? "" : n.agenteId().trim();
        if (!agente.matches("[A-Za-z0-9_.-]{1,50}")) {
            errores.add("Elige el agente (su ID de Wolkvox).");
        }
        if (n.tipo() == null) {
            errores.add("Elige el tipo de excepción.");
        }
        String regla = n.regla() == null ? "" : n.regla().trim();
        boolean conRegla = n.tipo() == Tipo.AMPLIAR_LIMITE || n.tipo() == Tipo.EXCLUIR_REGLA;
        if (conRegla && regla.isEmpty()) {
            errores.add("Elige la regla a la que aplica.");
        }
        if (n.tipo() == Tipo.AMPLIAR_LIMITE && (n.nuevoLimiteMinutos() == null || n.nuevoLimiteMinutos() < 1
                || n.nuevoLimiteMinutos() > 24 * 60)) {
            errores.add("Escribe el nuevo límite en minutos (de 1 a 1440).");
        }
        String motivo = n.motivo() == null ? "" : n.motivo().trim();
        if (motivo.isEmpty()) {
            errores.add("Escribe el motivo de la excepción.");
        } else if (motivo.length() > 1000) {
            errores.add("El motivo es muy largo (máximo 1000 caracteres).");
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        String nombre = n.agenteNombre() == null ? null : Textos.recortar(n.agenteNombre().trim(), 300);
        return new NuevaExcepcion(agente, nombre, n.tipo(), conRegla ? Textos.recortar(regla, 200) : null,
                n.tipo() == Tipo.AMPLIAR_LIMITE ? n.nuevoLimiteMinutos() : null, motivo);
    }

    private static void existe(long operacionId) {
        if (Operacion.findById(operacionId) == null) {
            throw new NoEncontradoException("La operación ya no existe.");
        }
    }

    private static VistaExcepcion vista(ExcepcionDia e) {
        return new VistaExcepcion(e.id, e.agenteId, e.agenteNombre, e.tipo, e.regla, e.nuevoLimiteSeg, e.motivo,
                e.creadaPor, e.creadaEn, e.activa, e.desactivadaPor, e.desactivadaEn, e.desconexionId);
    }
}
