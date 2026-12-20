package com.alertas.wolkvox.api;

import com.alertas.wolkvox.error.PlantaException;
import com.alertas.wolkvox.error.ValidacionException;
import com.alertas.wolkvox.operacion.Division;
import com.alertas.wolkvox.planta.CruceDocumentosWolkvox;
import com.alertas.wolkvox.planta.PlantaBaseDatos;
import com.alertas.wolkvox.reporte.ServicioReporteDivision;
import com.alertas.wolkvox.reporte.ServicioReporteDivision.ReporteDivision;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;

/** Divisiones (ASSET, ACTIVITY, SEP): vehículos de su tabla y reporte general de sus campañas. */
@Path("/api/divisiones")
@Produces(MediaType.APPLICATION_JSON)
public class DivisionesRecurso {

    @Inject
    PlantaBaseDatos baseDatos;

    @Inject
    CruceDocumentosWolkvox cruce;

    @Inject
    ServicioReporteDivision reportes;

    @Inject
    Clock reloj;

    /**
     * @param baseConfigurada si se puede leer la base analítica
     * @param cruceConfigurado si está la URL de Wolkvox para cruzar por documento (ACTIVITY y SEP)
     */
    public record InfoDivisiones(boolean baseConfigurada, List<String> faltantes, boolean cruceConfigurado,
                                 List<InfoDivision> divisiones) {
    }

    public record InfoDivision(Division division, String tabla, boolean cruzaPorDocumento) {
    }

    @GET
    public InfoDivisiones listar() {
        PlantaBaseDatos.Estado estado = baseDatos.estado();
        return new InfoDivisiones(estado.configurada(), estado.faltantes(), cruce.configurado(),
                Arrays.stream(Division.values())
                        .map(d -> new InfoDivision(d, d.tablaPlanta(), d.cruzaPorDocumento())).toList());
    }

    /** Valores de VEHICULO de la tabla de la división, para elegir la campaña. */
    @GET
    @Path("/{division}/vehiculos")
    public List<String> vehiculos(@PathParam("division") String division) throws PlantaException {
        return baseDatos.vehiculos(division(division));
    }

    /** Reporte general de alertas de todas las campañas de la división (por defecto, hoy). */
    @GET
    @Path("/{division}/reporte")
    public ReporteDivision reporte(@PathParam("division") String division, @QueryParam("desde") String desde,
                                   @QueryParam("hasta") String hasta) {
        LocalDate[] rango = rango(desde, hasta);
        return reportes.resumen(division(division), rango[0], rango[1]);
    }

    @GET
    @Path("/{division}/reporte/excel")
    @Produces(Descargas.XLSX)
    public Response excel(@PathParam("division") String division, @QueryParam("desde") String desde,
                          @QueryParam("hasta") String hasta) {
        LocalDate[] rango = rango(desde, hasta);
        ServicioReporteDivision.Archivo archivo = reportes.excel(division(division), rango[0], rango[1]);
        return Descargas.excel(archivo.nombre(), archivo.contenido());
    }

    private static Division division(String valor) {
        return Division.leer(valor).orElseThrow(() -> new ValidacionException("La división debe ser ASSET, ACTIVITY o SEP."));
    }

    private LocalDate[] rango(String desde, String hasta) {
        LocalDate hoy = LocalDate.now(reloj);
        LocalDate d = fecha(desde, hoy);
        LocalDate h = fecha(hasta, d);
        ServicioReporteDivision.validarRango(d, h);
        return new LocalDate[]{d, h};
    }

    private static LocalDate fecha(String texto, LocalDate porDefecto) {
        if (texto == null || texto.isBlank()) {
            return porDefecto;
        }
        try {
            return LocalDate.parse(texto.trim());
        } catch (DateTimeParseException e) {
            throw new ValidacionException("La fecha debe tener el formato AAAA-MM-DD.");
        }
    }
}
