package com.alertas.wolkvox.api;

import com.alertas.wolkvox.reporte.ServicioReporte;
import com.alertas.wolkvox.reporte.ServicioReporte.ArchivoDescarga;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;

/** Descarga del Excel de un reporte del historial. */
@Path("/api/reportes")
public class ExcelReporteRecurso {

    @Inject
    ServicioReporte reportes;

    @GET
    @Path("/{reporteId}/excel")
    @Produces(Descargas.XLSX)
    public Response excel(@PathParam("reporteId") long reporteId) {
        ArchivoDescarga archivo = reportes.excel(reporteId);
        return Descargas.excel(archivo.nombre(), archivo.contenido());
    }
}
