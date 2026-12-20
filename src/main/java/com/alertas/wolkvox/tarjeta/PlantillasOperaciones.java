package com.alertas.wolkvox.tarjeta;

import com.alertas.wolkvox.error.NoEncontradoException;
import com.alertas.wolkvox.error.NotificacionException;
import com.alertas.wolkvox.error.ValidacionException;
import com.alertas.wolkvox.notificacion.FabricaNotificadores;
import com.alertas.wolkvox.persistencia.Operacion;
import com.alertas.wolkvox.seguridad.Auditoria;
import com.alertas.wolkvox.seguridad.CifradoSecretos;
import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/** La tarjeta de Teams de cada operación: guardarla, ver la vista previa y enviar una prueba. */
@ApplicationScoped
public class PlantillasOperaciones {


    @Inject
    ServicioTarjeta tarjetas;

    @Inject
    FabricaNotificadores notificadores;

    @Inject
    CifradoSecretos cifrado;

    @Inject
    Clock reloj;

    @Inject
    Auditoria auditoria;

    public record VistaPrevia(JsonNode tarjeta, List<String> advertencias, int bytes, int filasMostradas) {
    }

    public record ResultadoPrueba(boolean ok, String mensaje) {
    }

    @Transactional
    public PlantillaTarjeta obtener(long operacionId) {
        return tarjetas.desdeJson(operacion(operacionId).plantillaTarjeta);
    }

    @Transactional
    public PlantillaTarjeta guardar(long operacionId, PlantillaTarjeta plantilla) {
        Operacion op = operacion(operacionId);
        PlantillaTarjeta valida = tarjetas.validar(plantilla);
        op.plantillaTarjeta = tarjetas.aJson(valida);
        op.actualizadaEn = LocalDateTime.now(reloj);
        op.actualizadaPor = auditoria.usuario();
        auditoria.registrar("guardar-tarjeta", "operacion=" + op.id + " (" + op.nombre + ") modo=" + valida.modo());
        return valida;
    }

    /** Vista previa con datos de ejemplo (no guarda nada). */
    public VistaPrevia vistaPrevia(long operacionId, PlantillaTarjeta plantilla) {
        String nombre = QuarkusTransaction.requiringNew().call(() -> operacion(operacionId).nombre);
        PlantillaTarjeta p = tarjetas.validar(plantilla);
        ServicioTarjeta.Renderizado r = tarjetas.renderizar(p, ServicioTarjeta.ejemplo(nombre, LocalDateTime.now(reloj)));
        return new VistaPrevia(r.tarjeta(), r.advertencias(), r.bytes().length, r.filasMostradas());
    }

    /** Envía la tarjeta con datos de ejemplo al canal de Teams de la operación. */
    public ResultadoPrueba enviarPrueba(long operacionId, PlantillaTarjeta plantilla) {
        Operacion op = QuarkusTransaction.requiringNew().call(() -> operacion(operacionId));
        if (op.webhookCifrado == null) {
            throw new ValidacionException("La operación no tiene enlace de Teams. Agrégalo en la pestaña General.");
        }
        PlantillaTarjeta p = tarjetas.validar(plantilla);
        auditoria.registrar("prueba-tarjeta", "operacion=" + op.id + " (" + op.nombre + ")");
        byte[] mensaje = tarjetas.renderizar(p, ServicioTarjeta.ejemplo("[PRUEBA] " + op.nombre,
                LocalDateTime.now(reloj))).bytes();
        try {
            notificadores.teams(cifrado.descifrar(op.webhookCifrado), p).enviar(mensaje);
            return new ResultadoPrueba(true, "Tarjeta de prueba enviada al canal de Teams.");
        } catch (NotificacionException e) {
            return new ResultadoPrueba(false, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ResultadoPrueba(false, "El envío se interrumpió.");
        }
    }

    private static Operacion operacion(long id) {
        Operacion op = Operacion.findById(id);
        if (op == null) {
            throw new NoEncontradoException("No existe la operación " + id + ".");
        }
        return op;
    }
}
