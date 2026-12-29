package com.covinoc.wolkvox.cargue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Envío de registros y remarcar contra un Wolkvox simulado. Datos inventados. */
@QuarkusTest
class ClienteCargueWolkvoxTest {

    private static HttpServer simulado;
    private static final List<String> peticiones = new CopyOnWriteArrayList<>();
    private static volatile int status = 200;
    private static volatile String respuesta = "{\"code\":200,\"msg\":\"ok\",\"total_registers\":\"3\"}";
    private static volatile long demoraMs = 0;

    @Inject
    ClienteCargueWolkvox cliente;

    @BeforeAll
    static void iniciar() throws IOException {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/campaign.php", ClienteCargueWolkvoxTest::responder);
        simulado.start();
    }

    @AfterAll
    static void detener() {
        simulado.stop(0);
    }

    @AfterEach
    void limpiar() {
        peticiones.clear();
        status = 200;
        respuesta = "{\"code\":200,\"msg\":\"ok\",\"total_registers\":\"3\"}";
        demoraMs = 0;
        cliente.usarTimeout(null);
    }

    private static void responder(HttpExchange e) throws IOException {
        String cuerpo = new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        peticiones.add(e.getRequestMethod() + " " + e.getRequestURI() + " token=" + e.getRequestHeaders().getFirst("wolkvox-token")
                + " " + cuerpo);
        try {
            Thread.sleep(demoraMs);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        byte[] b = respuesta.getBytes(StandardCharsets.UTF_8);
        e.sendResponseHeaders(status, b.length);
        e.getResponseBody().write(b);
        e.close();
    }

    private static String servidor() {
        return String.valueOf(simulado.getAddress().getPort());
    }

    private static List<ObjectNode> registros(int n) {
        List<ObjectNode> l = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) {
            ObjectNode r = JsonNodeFactory.instance.objectNode();
            r.put("customer_name", "CLIENTE " + i);
            r.put("tel1", "9573001112233");
            l.add(r);
        }
        return l;
    }

    @Test
    void confirmadoPredictivaLlevaStop() {
        ResultadoEnvio r = cliente.agregar(servidor(), "tok-prueba", FormatoBase.PREDICTIVA, "7001", registros(3));
        assertEquals(new ResultadoEnvio.Confirmado(3), r);
        String p = peticiones.get(0);
        assertTrue(p.startsWith("POST /api/v2/campaign.php?api=add_record&type_campaign=predictive&campaign_id=7001&campaign_status=stop"), p);
        assertTrue(p.contains("token=tok-prueba"));
        assertTrue(p.contains("\"customer_name\":\"CLIENTE 0\""), p);
    }

    @Test
    void previewSinCampaignStatus() {
        cliente.agregar(servidor(), "tok-prueba", FormatoBase.PREVIEW, "7002", registros(1));
        String p = peticiones.get(0);
        assertTrue(p.contains("type_campaign=preview&campaign_id=7002"), p);
        assertFalse(p.contains("campaign_status"), p);
    }

    @Test
    void errorHttpEsRechazado() {
        status = 429;
        respuesta = "{\"code\":429,\"error\":\"too many\"}";
        assertInstanceOf(ResultadoEnvio.Rechazado.class, cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1)));
    }

    @Test
    void errorEnElJsonEsRechazado() {
        respuesta = "{\"code\":400,\"error\":\"campaign not found\",\"msg\":\"\"}";
        assertInstanceOf(ResultadoEnvio.Rechazado.class, cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1)));
    }

    @Test
    void sinRespuestaATiempoEsIncierto() {
        cliente.usarTimeout(Duration.ofMillis(300));
        demoraMs = 1500;
        assertInstanceOf(ResultadoEnvio.Incierto.class, cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1)));
    }

    @Test
    void respuestaIlegibleEsIncierta() {
        respuesta = "<html>gateway</html>";
        assertInstanceOf(ResultadoEnvio.Incierto.class, cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1)));
    }

    @Test
    void remarcarEnviaElCuerpoExacto() {
        respuesta = "{\"code\":\"200\",\"error\":null,\"msg\":\"12 registros\",\"data\":{\"campaign_id\":\"7001\",\"affected_records\":\"12\"}}";
        ResultadoEnvio r = cliente.remarcar(servidor(), "t", "7001", "NO-ANSWER");
        assertEquals(new ResultadoEnvio.Confirmado(12), r);
        String p = peticiones.get(0);
        assertTrue(p.startsWith("PUT /api/v2/campaign.php?api=recall_records&campaign_id=7001"), p);
        assertTrue(p.endsWith("{\"field\":\"Cod_Machine\",\"value\":\"NO-ANSWER\"}"), p);
    }
}
