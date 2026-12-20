package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.dominio.OrigenReporte;
import com.covinoc.wolkvox.dominio.ResultadoReporte;
import com.covinoc.wolkvox.error.ReporteExcelException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.reporte.ServicioAcumuladoDia;
import com.covinoc.wolkvox.reporte.ServicioAcumuladoDia.ResumenDia;
import com.covinoc.wolkvox.reporte.ServicioReporte;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Reportes de una operación: generar uno manual, ver el historial y el acumulado del día. */
@Path("/api/operaciones/{id}/reportes")
@Produces(MediaType.APPLICATION_JSON)
public class ReportesRecurso {

    @Inject
    ServicioReporte reportes;

    @Inject
    ServicioAcumuladoDia acumulado;

    @GET
    public List<ResultadoReporte> historial(@PathParam("id") long id, @QueryParam("limite") @DefaultValue("50") int limite) {
        return reportes.historial(id, limite);
    }

    @POST
    public ResultadoReporte generar(@PathParam("id") long id) {
        return reportes.ejecutar(id, OrigenReporte.MANUAL);
    }

    /** Resumen del acumulado de un día (por defecto hoy): alertas, agentes y totales por skill. */
    @GET
    @Path("/dia")
    public ResumenDia dia(@PathParam("id") long id, @QueryParam("fecha") String fecha) {
        return acumulado.resumen(id, fecha(fecha));
    }

    /** Excel con todas las alertas de un día. */
    @GET
    @Path("/dia/excel")
    @Produces(Descargas.XLSX)
    public Response excelDia(@PathParam("id") long id, @QueryParam("fecha") String fecha) throws ReporteExcelException {
        ServicioReporte.ArchivoDescarga archivo = acumulado.excel(id, fecha(fecha));
        return Descargas.excel(archivo.nombre(), archivo.contenido());
    }

    private LocalDate fecha(String texto) {
        if (texto == null || texto.isBlank()) {
            return acumulado.hoy();
        }
        try {
            return LocalDate.parse(texto.trim());
        } catch (DateTimeParseException e) {
            throw new ValidacionException("La fecha debe tener el formato AAAA-MM-DD.");
        }
    }
}
