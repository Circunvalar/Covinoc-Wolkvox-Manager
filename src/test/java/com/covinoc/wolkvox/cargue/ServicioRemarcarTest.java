package com.covinoc.wolkvox.cargue;

import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Remarcar no contactados (predictivas) y +1 manual (preview). Wolkvox falso, datos inventados. */
@QuarkusTest
class ServicioRemarcarTest {

    @Inject
    ServicioRemarcar remarcar;

    @Inject
    Clock reloj;

    private final List<String> pedidos = new CopyOnWriteArrayList<>();
    private final List<Duration> pausas = new CopyOnWriteArrayList<>();
    private long operacionId;
    private long pds;
    private long preview;

    @BeforeEach
    void preparar() {
        operacionId = given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON)
                .body(Map.of("nombre", "Remarcar Prueba " + System.nanoTime(), "division", "ACTIVITY", "vehiculo", "X",
                        "servidorWolkvox", "18998", "token", "token-prueba-remarcar"))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        pds = campanaConFila("7101", "predictive");
        preview = campanaConFila("7102", "preview");
        remarcar.usarPausa(pausas::add);
        remarcar.usarRemarcador((servidor, token, campaignId, valor) -> {
            pedidos.add(campaignId + ":" + valor);
            return "BUSY".equals(valor) ? new ResultadoEnvio.Rechazado("HTTP 500") : new ResultadoEnvio.Confirmado(10);
        });
    }

    @AfterEach
    void restaurar() {
        remarcar.usarPausa(null);
        remarcar.usarRemarcador(null);
    }

    private long campanaConFila(String id, String tipo) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = new Campana();
            c.operacionId = operacionId;
            c.campaignId = id;
            c.nombre = "CAMPANA " + id;
            c.tipoWolkvox = tipo;
            c.agregadaPor = "prueba";
            c.agregadaEn = LocalDateTime.now();
            c.consultadaEn = LocalDateTime.now();
            c.persist();
            FilaBitacora f = new FilaBitacora();
            f.fecha = LocalDate.now(reloj);
            f.operacionId = operacionId;
            f.campanaId = c.id;
            f.campaignId = id;
            f.nombreLista = "LISTA_" + id;
            f.horaInicio = "10:00";
            f.horaFinal = "17:00";
            f.estrategiaMarcacion = "PREDICTIVA";
            f.estadoCargue = FilaBitacora.Estado.CARGADA;
            f.creadaEn = LocalDateTime.now();
            f.persist();
            return c.id;
        });
    }

    private int remarcaciones(long campana) {
        return QuarkusTransaction.requiringNew().call(() -> FilaBitacora.buscar(LocalDate.now(reloj), campana).orElseThrow().remarcaciones);
    }

    @Test
    void remarcaLosOchoResultadosEnOrden() {
        ServicioRemarcar.Resultado r = remarcar.remarcar(operacionId, pds);
        assertEquals(List.of("7101:NO-ANSWER", "7101:ANSWER-MACHINE", "7101:BUSY", "7101:ABANDON", "7101:FAILED",
                "7101:CONGESTION", "7101:UNKNOWN", "7101:NA"), pedidos);
        assertEquals(7, pausas.size());
        assertEquals(70, r.remarcados(), "7 confirmados de 10");
        assertEquals(List.of("BUSY"), r.fallidos());
        assertEquals(1, remarcaciones(pds));
    }

    @Test
    void previewNoSeRemarcaPorLaApi() {
        ValidacionException e = assertThrows(ValidacionException.class, () -> remarcar.remarcar(operacionId, preview));
        assertTrue(e.getMessage().contains("preview"), e.getMessage());
        assertTrue(pedidos.isEmpty());
    }

    @Test
    void sumarUnaManual() {
        remarcar.sumarUna(operacionId, preview);
        remarcar.sumarUna(operacionId, preview);
        assertEquals(2, remarcaciones(preview));
    }

    @Test
    void sinBaseHoyNoSeRemarca() {
        long sinFila = QuarkusTransaction.requiringNew().call(() -> {
            Campana c = new Campana();
            c.operacionId = operacionId;
            c.campaignId = "7103";
            c.nombre = "SIN BASE";
            c.tipoWolkvox = "predictive";
            c.agregadaPor = "prueba";
            c.agregadaEn = LocalDateTime.now();
            c.consultadaEn = LocalDateTime.now();
            c.persist();
            return c.id;
        });
        ValidacionException e = assertThrows(ValidacionException.class, () -> remarcar.remarcar(operacionId, sinFila));
        assertTrue(e.getMessage().contains("no tiene base cargada hoy"), e.getMessage());
    }
}
