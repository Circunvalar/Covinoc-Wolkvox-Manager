package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.error.AlertasException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import jakarta.persistence.OptimisticLockException;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.hibernate.StaleStateException;
import org.jboss.logging.Logger;
import org.jboss.resteasy.reactive.RestResponse;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Convierte los errores en respuestas JSON {"mensaje": "...", "errores": [...]} que la página
 * muestra tal cual. Nunca se envían trazas técnicas al navegador: los errores inesperados se
 * registran en el log con un código de referencia.
 */
public class ManejadorErrores {

    private static final Logger LOG = Logger.getLogger(ManejadorErrores.class);

    @ServerExceptionMapper
    public RestResponse<Map<String, Object>> validacion(ValidacionException e) {
        String mensaje = e.errores().size() == 1 ? e.errores().get(0) : "Revisa los datos: hay " + e.errores().size() + " problema(s).";
        return respuesta(Response.Status.BAD_REQUEST, mensaje, e.errores());
    }

    @ServerExceptionMapper
    public RestResponse<Map<String, Object>> noEncontrado(NoEncontradoException e) {
        return respuesta(Response.Status.NOT_FOUND, e.getMessage(), List.of());
    }

    @ServerExceptionMapper
    public RestResponse<Map<String, Object>> enCurso(com.covinoc.wolkvox.error.EnCursoException e) {
        return respuesta(Response.Status.CONFLICT, e.getMessage(), List.of());
    }

    /** Errores conocidos del negocio (Excel inválido, planta activa sin columnas...). */
    @ServerExceptionMapper
    public RestResponse<Map<String, Object>> negocio(AlertasException e) {
        return respuesta(Response.Status.BAD_REQUEST, e.getMessage(), List.of());
    }

    @ServerExceptionMapper({OptimisticLockException.class, StaleStateException.class})
    public RestResponse<Map<String, Object>> conflicto(RuntimeException e) {
        return respuesta(Response.Status.CONFLICT, "Alguien más cambió estos datos al mismo tiempo. Recarga la página.", List.of());
    }

    @ServerExceptionMapper
    public RestResponse<Map<String, Object>> web(WebApplicationException e) {
        int status = e.getResponse().getStatus();
        String mensaje = switch (status) {
            case 404 -> "No existe esa dirección.";
            case 405 -> "Operación no permitida.";
            case 413 -> "El archivo es demasiado grande (máximo 10 MB).";
            case 415 -> "Formato no soportado.";
            default -> status < 500 ? "Petición inválida." : "Error del servidor.";
        };
        return RestResponse.ResponseBuilder.<Map<String, Object>>create(status).entity(cuerpo(mensaje, List.of())).build();
    }

    @ServerExceptionMapper
    public RestResponse<Map<String, Object>> inesperado(Exception e) {
        String referencia = UUID.randomUUID().toString().substring(0, 8);
        LOG.errorf(e, "Error inesperado (referencia %s)", referencia);
        return respuesta(Response.Status.INTERNAL_SERVER_ERROR,
                "Ocurrió un error inesperado. Referencia " + referencia + " (detalle en logs/covinoc-wolkvox-manager.log).", List.of());
    }

    private static RestResponse<Map<String, Object>> respuesta(Response.Status status, String mensaje, List<String> errores) {
        return RestResponse.status(status, cuerpo(mensaje, errores));
    }

    private static Map<String, Object> cuerpo(String mensaje, List<String> errores) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("mensaje", mensaje);
        c.put("errores", errores);
        return c;
    }
}
