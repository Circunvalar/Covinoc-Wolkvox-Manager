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

    @Test
    void exitoComoLoDocumentaWolkvox() {
        // Ejemplo oficial: código 201 y total_registers en blanco
        status = 201;
        respuesta = "{\"code\":\"201\",\"error\":null,\"msg\":\"All records has been added successfully\","
                + "\"data\":[{\"total_registers\":\" \"}]}";
        assertEquals(new ResultadoEnvio.Confirmado(3), cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(3)));
    }

    @Test
    void usaTotalSuccessCuandoViene() {
        respuesta = "{\"code\":\"201\",\"error\":null,\"msg\":\"ok\","
                + "\"data\":[{\"total_registers\":\"3\",\"total_success\":\"3\",\"total_errors\":\"0\",\"array_errors\":[]}]}";
        assertEquals(new ResultadoEnvio.Confirmado(3), cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(3)));
    }

    @Test
    void datosRechazadosTraeLosMotivosSinDatosDeClientes() {
        status = 404;
        respuesta = "{\"code\":\"404\",\"error\":\"Not Found\",\"msg\":\"0 records has been added, please validate the data\","
                + "\"data\":[{\"total_registers\":\"3\",\"total_success\":\"0\",\"total_errors\":\"3\",\"array_errors\":["
                + "{\"customer_name\":\"CLIENTE 0\",\"tel1\":\"9573001112233\",\"error\":\"Invalid phone\"},"
                + "{\"customer_name\":\"CLIENTE 1\",\"tel1\":\"9573001112233\",\"error\":\"Invalid phone\"},"
                + "{\"customer_name\":\"CLIENTE 2\",\"tel1\":\"9573001112233\",\"message\":\"Duplicated record\"}]}]}";
        ResultadoEnvio r = cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(3));
        ResultadoEnvio.DatosRechazados d = assertInstanceOf(ResultadoEnvio.DatosRechazados.class, r);
        assertEquals(0, d.aceptados());
        assertEquals(3, d.rechazados());
        assertTrue(d.motivo().contains("Invalid phone (2)"), d.motivo());
        assertTrue(d.motivo().contains("Duplicated record (1)"), d.motivo());
        assertFalse(d.motivo().contains("CLIENTE"), d.motivo());
        assertFalse(d.motivo().contains("3001112233"), d.motivo());
    }

    @Test
    void datosRechazadosSinMotivoDiceQueCamposTrae() {
        status = 404;
        respuesta = "{\"code\":\"404\",\"error\":\"Not Found\",\"msg\":\"0 records has been added, please validate the data\","
                + "\"data\":[{\"total_registers\":\"1\",\"total_success\":\"0\",\"total_errors\":\"1\",\"array_errors\":["
                + "{\"customer_name\":\"CLIENTE 0\",\"tel1\":\"9573001112233\"}]}]}";
        ResultadoEnvio.DatosRechazados d = assertInstanceOf(ResultadoEnvio.DatosRechazados.class,
                cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1)));
        assertTrue(d.motivo().contains("customer_name, tel1"), d.motivo());
        assertFalse(d.motivo().contains("CLIENTE"), d.motivo());
    }

    @Test
    void parcialCuentaLosAceptados() {
        respuesta = "{\"code\":\"206\",\"error\":null,\"msg\":\"2 records has been added\","
                + "\"data\":[{\"total_registers\":\"3\",\"total_success\":\"2\",\"total_errors\":\"1\","
                + "\"array_errors\":[{\"error\":\"Invalid gender\"}]}]}";
        ResultadoEnvio.DatosRechazados d = assertInstanceOf(ResultadoEnvio.DatosRechazados.class,
                cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(3)));
        assertEquals(2, d.aceptados());
        assertEquals(1, d.rechazados());
    }

    @Test
    void errorHttpNoCopiaLaRespuestaCruda() {
        status = 500;
        respuesta = "{\"code\":500,\"error\":\"Server error\",\"detalle\":\"CLIENTE 9 3001112233\"}";
        ResultadoEnvio.Rechazado x = assertInstanceOf(ResultadoEnvio.Rechazado.class,
                cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1)));
        assertTrue(x.motivo().contains("HTTP 500"), x.motivo());
        assertFalse(x.motivo().contains("CLIENTE"), x.motivo());
    }

    @Test
    void completaLosCamposDelEsquemaDeWolkvox() throws Exception {
        cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(1));
        com.fasterxml.jackson.databind.JsonNode r = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(peticiones.get(0).substring(peticiones.get(0).indexOf('['))).get(0);
        for (String campo : List.of("customer_name", "age", "opt12", "tel10", "tel_extra", "email", "recall_date", "recall_telephone")) {
            assertTrue(r.has(campo), "predictiva sin " + campo + ": " + r);
        }
        assertEquals("CLIENTE 0", r.get("customer_name").asText());
        assertEquals("", r.get("recall_telephone").asText());

        peticiones.clear();
        cliente.agregar(servidor(), "t", FormatoBase.PREVIEW, "7002", registros(1));
        com.fasterxml.jackson.databind.JsonNode v = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(peticiones.get(0).substring(peticiones.get(0).indexOf('['))).get(0);
        assertTrue(v.has("agent_id"), v.toString());
        assertFalse(v.has("recall_telephone"), v.toString());
    }

    @Test
    void agrupaLosMotivosQueSoloCambianLaPosicion() {
        status = 404;
        respuesta = "{\"code\":\"404\",\"error\":\"Not Found\",\"msg\":\"0 records has been added, please validate the data\","
                + "\"data\":[{\"total_registers\":\"3\",\"total_success\":\"0\",\"total_errors\":\"3\",\"array_errors\":["
                + "{\"error\":\"Incomplete fields, object position 0\",\"msg\":\"Send the required fields according to the schema\"},"
                + "{\"error\":\"Incomplete fields, object position 1\",\"msg\":\"Send the required fields according to the schema\"},"
                + "{\"error\":\"Incomplete fields, object position 2\",\"msg\":\"Send the required fields according to the schema\"}]}]}";
        ResultadoEnvio.DatosRechazados d = assertInstanceOf(ResultadoEnvio.DatosRechazados.class,
                cliente.agregar(servidor(), "t", FormatoBase.PREDICTIVA, "7001", registros(3)));
        assertEquals("Incomplete fields; Send the required fields according to the schema (3)", d.motivo());
    }
}
