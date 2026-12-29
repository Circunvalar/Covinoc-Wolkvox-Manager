package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.bitacora.CierreDia;
import com.covinoc.wolkvox.bitacora.EscritorBitacora;
import com.covinoc.wolkvox.bitacora.ServicioBitacora;
import com.covinoc.wolkvox.cargue.ServicioRemarcar;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.seguridad.Auditoria;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Bitácora (una para todas las operaciones): filas del día, observaciones, remarcar, cierre y ajustes. */
@Path("/api/bitacora")
public class BitacoraRecurso {

    public record Observacion(long campanaId, String texto) {
    }

    public record Campanas(List<Long> campanas) {
    }

    public record UnaCampana(long campanaId) {
    }

    public record Emparejado(String aviso) {
    }

    @Inject
    ServicioBitacora bitacora;

    @Inject
    ServicioRemarcar remarcar;

    @Inject
    CierreDia cierre;

    @Inject
    EscritorBitacora escritor;

    @Inject
    Auditoria auditoria;

    @GET
    public ServicioBitacora.Dia dia(@QueryParam("fecha") String fecha) {
        try {
            return bitacora.dia(fecha == null || fecha.isBlank() ? null : LocalDate.parse(fecha));
        } catch (DateTimeParseException e) {
            throw new ValidacionException("La fecha va como aaaa-mm-dd.");
        }
    }

    @PUT
    @Path("/observacion")
    public void observacion(Observacion datos) {
        if (datos == null) {
            throw new ValidacionException("Falta la observación.");
        }
        bitacora.observacion(datos.campanaId(), datos.texto());
    }

    /** Vacío = todas las campañas activas hoy. */
    @POST
    @Path("/cierre")
    public List<CierreDia.Resultado> cerrar(Campanas datos) {
        List<Long> ids = datos == null || datos.campanas() == null || datos.campanas().isEmpty() ? bitacora.activasHoy() : datos.campanas();
        if (ids.isEmpty()) {
            throw new ValidacionException("No hay campañas activas hoy.");
        }
        List<CierreDia.Resultado> r = cierre.cerrar(ids, auditoria.usuario());
        auditoria.registrar("cierre-dia", "campanas=" + ids.size() + " errores=" + r.stream().filter(x -> x.error() != null).count());
        return r;
    }

    @POST
    @Path("/emparejar")
    public Emparejado emparejar() {
        escritor.escribirApp();
        return new Emparejado(escritor.emparejar());
    }

    @POST
    @Path("/remarcar")
    public ServicioRemarcar.Resultado remarcar(UnaCampana datos) {
        if (datos == null) {
            throw new ValidacionException("Falta la campaña.");
        }
        return remarcar.remarcar(bitacora.operacionDe(datos.campanaId()), datos.campanaId());
    }

    @POST
    @Path("/remarcacion-manual")
    public void remarcacionManual(UnaCampana datos) {
        if (datos == null) {
            throw new ValidacionException("Falta la campaña.");
        }
        remarcar.sumarUna(bitacora.operacionDe(datos.campanaId()), datos.campanaId());
    }

    @GET
    @Path("/ajustes")
    public ServicioBitacora.Ajustes ajustes() {
        return bitacora.ajustes();
    }

    @PUT
    @Path("/ajustes")
    public ServicioBitacora.Ajustes guardarAjustes(ServicioBitacora.Ajustes datos) {
        return bitacora.guardarAjustes(datos);
    }
}
