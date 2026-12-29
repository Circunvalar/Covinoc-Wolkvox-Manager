package com.covinoc.wolkvox.cargue;

import com.covinoc.wolkvox.bitacora.CambioBitacora;
import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.campanas.TipoCampana;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.seguridad.Auditoria;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Remarcar los no contactados de una campaña predictiva (Wolkvox recall_records, un resultado por
 * petición, con la pausa del cargue entre una y otra) y el +1 manual para preview. Cada remarcación
 * suma 1 a REMARCACIONES en la fila de hoy.
 */
@ApplicationScoped
public class ServicioRemarcar {

    public static final List<String> NO_CONTACTADOS = List.of("NO-ANSWER", "ANSWER-MACHINE", "BUSY", "ABANDON", "FAILED",
            "CONGESTION", "UNKNOWN", "NA");

    public record Resultado(int remarcados, List<String> fallidos) {
    }

    @FunctionalInterface
    interface Remarcador {
        ResultadoEnvio remarcar(String servidor, String token, String campaignId, String valor);
    }

    @Inject
    ClienteCargueWolkvox cliente;

    @Inject
    ConexionOperacion conexiones;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    @Inject
    Event<CambioBitacora> cambios;

    private volatile Pausa pausa;
    private volatile Remarcador remarcador;

    void usarPausa(Pausa p) {
        this.pausa = p;
    }

    void usarRemarcador(Remarcador r) {
        this.remarcador = r;
    }

    public Resultado remarcar(long operacionId, long campanaId) {
        Campana c = campanaConBase(operacionId, campanaId);
        if (TipoCampana.desde(c.tipoWolkvox) == TipoCampana.PREVIEW) {
            throw new ValidacionException("Wolkvox solo permite remarcar por la API campañas predictivas; en preview remarca en "
                    + "Wolkvox y usa +1 remarcación.");
        }
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        int segundos = QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().pausaSegundos);
        Remarcador r = remarcador != null ? remarcador : cliente::remarcar;
        int total = 0;
        List<String> fallidos = new ArrayList<>();
        for (int i = 0; i < NO_CONTACTADOS.size(); i++) {
            if (i > 0) {
                esperar(Duration.ofSeconds(segundos));
            }
            String valor = NO_CONTACTADOS.get(i);
            ResultadoEnvio res = r.remarcar(op.servidor(), op.token(), c.campaignId, valor);
            if (res instanceof ResultadoEnvio.Confirmado ok) {
                total += ok.registros();
            } else {
                fallidos.add(valor);
            }
        }
        if (fallidos.size() < NO_CONTACTADOS.size()) {
            sumar(campanaId);
        }
        auditoria.registrar("remarcar", "operacion=" + operacionId + " campana=" + c.campaignId + " remarcados=" + total
                + (fallidos.isEmpty() ? "" : " fallidos=" + String.join(",", fallidos)));
        return new Resultado(total, fallidos);
    }

    public void sumarUna(long operacionId, long campanaId) {
        Campana c = campanaConBase(operacionId, campanaId);
        sumar(campanaId);
        auditoria.registrar("remarcacion-manual", "operacion=" + operacionId + " campana=" + c.campaignId);
    }

    private void sumar(long campanaId) {
        QuarkusTransaction.requiringNew().run(() -> FilaBitacora.buscar(LocalDate.now(reloj), campanaId)
                .ifPresent(f -> f.remarcaciones++));
        cambios.fire(new CambioBitacora());
    }

    private Campana campanaConBase(long operacionId, long campanaId) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = Campana.findById(campanaId);
            if (c == null || c.operacionId != operacionId) {
                throw new ValidacionException("La campaña no es de esta operación.");
            }
            if (FilaBitacora.buscar(LocalDate.now(reloj), campanaId).isEmpty()) {
                throw new ValidacionException("La campaña " + c.campaignId + " no tiene base cargada hoy por la app.");
            }
            return c;
        });
    }

    private void esperar(Duration d) {
        try {
            (pausa != null ? pausa : (Pausa) x -> Thread.sleep(x.toMillis())).esperar(d);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ValidacionException("Se interrumpió la remarcación.");
        }
    }
}
