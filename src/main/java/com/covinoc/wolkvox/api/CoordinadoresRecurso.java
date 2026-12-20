package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.coordinadores.ArchivoCoordinadores;
import com.covinoc.wolkvox.coordinadores.ServicioCoordinadores;
import com.covinoc.wolkvox.coordinadores.ServicioCoordinadores.Coordinador;
import com.covinoc.wolkvox.coordinadores.ServicioCoordinadores.ListaCoordinadores;
import com.covinoc.wolkvox.error.NoEncontradoException;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/** Coordinadores de las tres divisiones y su correo (guardado en datos/coordinadores.xlsx). */
@Path("/api/coordinadores")
@Produces(MediaType.APPLICATION_JSON)
public class CoordinadoresRecurso {

    @Inject
    ServicioCoordinadores servicio;

    @Inject
    ArchivoCoordinadores archivo;

    public record CambioCorreo(String nombre, String correo) {
    }

    @GET
    public ListaCoordinadores listar(@QueryParam("recargar") @DefaultValue("false") boolean recargar) {
        return servicio.listar(recargar);
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public Coordinador guardar(CambioCorreo cambio) {
        return servicio.guardarCorreo(cambio == null ? null : cambio.nombre(), cambio == null ? null : cambio.correo());
    }

    /** El Excel de coordinadores tal como está guardado. */
    @GET
    @Path("/excel")
    @Produces(Descargas.XLSX)
    public Response excel() {
        byte[] contenido = archivo.contenido()
                .orElseThrow(() -> new NoEncontradoException("Todavía no hay correos guardados: el archivo se crea al guardar el primero."));
        return Descargas.excel("coordinadores.xlsx", contenido);
    }
}
