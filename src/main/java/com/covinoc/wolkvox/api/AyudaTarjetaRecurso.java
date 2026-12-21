package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.tarjeta.DatosTarjeta;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta;
import com.covinoc.wolkvox.tarjeta.ServicioTarjeta;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Ayuda del editor de tarjetas (variables, columnas, colores) y conversión a modo avanzado. */
@Path("/api/tarjeta")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AyudaTarjetaRecurso {

    public record JsonAvanzado(String json) {
    }

    public record CampoAyuda(String campo, String variable, String tituloPorDefecto) {
    }

    public record Ayuda(Map<String, String> variables, Map<String, String> variablesGrupo,
                        Map<String, String> variablesAlerta, Map<String, String> variablesDesconexion, List<CampoAyuda> campos, List<String> colores,
                        PlantillaTarjeta porDefecto) {
    }

    @Inject
    ServicioTarjeta tarjetas;

    /** La plantilla del modo visual convertida a JSON, para seguir editándola en modo avanzado. */
    @POST
    @Path("/json-avanzado")
    public JsonAvanzado aJsonAvanzado(PlantillaTarjeta plantilla) {
        return new JsonAvanzado(tarjetas.comoJsonAvanzado(plantilla == null ? PlantillaTarjeta.porDefecto() : plantilla));
    }

    @GET
    @Path("/ayuda")
    public Ayuda ayuda() {
        return new Ayuda(DatosTarjeta.VARIABLES, DatosTarjeta.VARIABLES_GRUPO, DatosTarjeta.VARIABLES_ALERTA, DatosTarjeta.VARIABLES_DESCONEXION,
                Arrays.stream(PlantillaTarjeta.Campo.values())
                        .map(c -> new CampoAyuda(c.name(), c.variable(), c.tituloPorDefecto())).toList(),
                Arrays.stream(PlantillaTarjeta.ColorTexto.values()).map(Enum::name).toList(),
                PlantillaTarjeta.porDefecto());
    }
}
