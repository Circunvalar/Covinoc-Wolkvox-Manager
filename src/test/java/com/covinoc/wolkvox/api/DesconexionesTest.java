package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Excepciones del día y desconexiones (CP-59 a CP-63, CP-69) con Wolkvox y Teams simulados.
 * Planta del día (Login - Logout): 1001 y 1002 conectados; 1003 salió hace 45 min, 1004 hace 10 min
 * 1005 hace 50 min y 1006 hace 2 min (margen de error). En el tiempo real solo están 1001 (Break 40 min) y 1002.
 */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DesconexionesTest {

    private static final String TOKEN = "token-desconexiones-5678";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static HttpServer simulado;
    private static final List<String> recibidosTeams = new CopyOnWriteArrayList<>();
    private static final List<String> consultasLoginLogout = new CopyOnWriteArrayList<>();
    private static long operacionId;

    /** Hora fija de la prueba: en Wolkvox la salida de quien se desconectó no cambia entre consultas. */
    private static final LocalDateTime ahora = LocalDateTime.now(ZoneId.of("America/Bogota"));

    @BeforeAll
    static void iniciarSimulados() throws Exception {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/real_time.php", ex -> responder(ex, """
                {"code":"200","error":null,"msg":"2 records were found","data":[
                  {"agent_id":"1001","agent_name":"Agente Uno (1)","agent_status":"Break","time_state_now":"00:40:00"},
                  {"agent_id":"1002","agent_name":"Agente Dos (2)","agent_status":"Ready","time_state_now":"00:01:00"}]}"""));
        simulado.createContext("/api/v2/reports_manager.php", ex -> {
            consultasLoginLogout.add(ex.getRequestURI().getRawQuery());
            responder(ex, "{\"code\":\"200\",\"error\":null,\"msg\":\"6 records were found\",\"data\":["
                    + fila("1001", ahora.minusMinutes(1)) + "," + fila("1002", ahora.minusMinutes(2)) + ","
                    + fila("1003", ahora.minusMinutes(45)) + "," + fila("1004", ahora.minusMinutes(10)) + ","
                    + fila("1005", ahora.minusMinutes(50)) + "," + fila("1006", ahora.minusMinutes(2)) + "]}");
        });
        simulado.createContext("/teams", ex -> {
            recibidosTeams.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.sendResponseHeaders(202, -1);
            ex.close();
        });
        simulado.start();
    }

    private static String fila(String id, LocalDateTime logout) {
        return "{\"agent_name\":\"AGENTE " + id + "\",\"agent_id\":\"" + id + "\",\"agent_dni\":\"9" + id
                + "\",\"date\":\"" + logout.toLocalDate() + "\",\"login\":\"" + HORA.format(logout.toLocalDate().atTime(0, 1))
                + "\",\"logout\":\"" + HORA.format(logout) + "\",\"login_time\":\"01:00:00\"}";
    }

    private static void responder(com.sun.net.httpserver.HttpExchange ex, String json) throws java.io.IOException {
        byte[] cuerpo = json.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(200, cuerpo.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(cuerpo);
        }
    }

    @AfterAll
    static void detenerSimulados() {
        simulado.stop(0);
    }

    private static RequestSpecification pagina() {
        return given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON);
    }

    private static String ruta(String resto) {
        return "/api/operaciones/" + operacionId + resto;
    }

    @Test
    @Order(1)
    void creaLaOperacionConSuPlanta() throws Exception {
        String puerto = String.valueOf(simulado.getAddress().getPort());
        operacionId = pagina().body(Map.of("nombre", "Desconexiones Prueba", "division", "SEP", "vehiculo", "SUR",
                        "servidorWolkvox", puerto, "token", TOKEN, "webhookTeams", "http://localhost:" + puerto + "/teams",
                        "periodicidadMinutos", 30, "enviarTeams", true))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR)
                .multiPart("archivo", "planta.xlsx", planta(), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .multiPart("columnaId", "Documento").multiPart("columnaNombre", "Asesor")
                .multiPart("columnaCoordinador", "Supervisor").multiPart("columnaCorreo", "Mail")
                .post(ruta("/planta")).then().statusCode(200).body("agentes", equalTo(6));
    }

    @Test
    @Order(2)
    void excepcionSinMotivoNoSeGuardaYConMotivoSi() {
        pagina().body(Map.of("agenteId", "1001", "tipo", "AMPLIAR_LIMITE", "regla", "Break", "nuevoLimiteMinutos", 60, "motivo", " "))
                .post(ruta("/excepciones")).then().statusCode(400).body("mensaje", containsString("motivo"));
        pagina().body(Map.of("agenteId", "1001", "agenteNombre", "Agente Uno", "tipo", "AMPLIAR_LIMITE", "regla", "Break",
                        "nuevoLimiteMinutos", 60, "motivo", "Pausa larga autorizada"))
                .post(ruta("/excepciones")).then().statusCode(200)
                .body("activa", equalTo(true))
                .body("nuevoLimiteSeg", equalTo(3600))
                .body("creadaPor", equalTo("local (sin inicio de sesión)"));
    }

    @Test
    @Order(3)
    void menosDe30MinutosSeNotificaYDesde30PasaARevision() {
        pagina().post(ruta("/reportes")).then().statusCode(200)
                .body("alertas", equalTo(0))
                .body("notificaciones", equalTo(List.of("Teams")))
                .body("advertencias", hasItem(containsString("excepciones del día: Agente Uno (1) (Break)")))
                .body("advertencias", hasItem(containsString("2 desconexión(es) de 30 minutos o más pasaron a revisión")));
        assertTrue(consultasLoginLogout.get(0).startsWith("api=agent_7&date_ini="), consultasLoginLogout.get(0));
        assertEquals(1, recibidosTeams.size());
        String tarjeta = recibidosTeams.get(0);
        assertTrue(tarjeta.contains("🔌 Agentes desconectados"), tarjeta);
        assertTrue(tarjeta.contains("AGENTE 1004") && tarjeta.contains("lleva 10 min"), "10 minutos: se notifica");
        assertFalse(tarjeta.contains("AGENTE 1003") || tarjeta.contains("AGENTE 1005"), "en revisión: no se notifica");
        assertFalse(tarjeta.contains("AGENTE 1006"), "menos de 3 minutos: margen de error, no se notifica");
        assertTrue(tarjeta.contains("<at>Laura Coordinadora</at>"), "etiqueta al coordinador");
        assertFalse(tarjeta.contains("Límite"), "la desconexión no muestra límite");

        given().get(ruta("/desconexiones")).then().statusCode(200)
                .body("agenteId", equalTo(List.of("1003", "1005")))
                .body("estado", equalTo(List.of("PENDIENTE", "PENDIENTE")))
                .body("coordinador", equalTo(List.of("Laura Coordinadora", "Laura Coordinadora")));
        assertEquals(2, pendientesDeEstaOperacion());
    }

    @Test
    @Order(4)
    void enRevisionNoSeRepiteNiSeNotifica() {
        pagina().post(ruta("/reportes")).then().statusCode(200);
        given().get(ruta("/desconexiones")).then().body("", hasSize(2));
        String tarjeta = recibidosTeams.get(1);
        assertTrue(tarjeta.contains("AGENTE 1004"));
        assertFalse(tarjeta.contains("AGENTE 1003") || tarjeta.contains("AGENTE 1005"), tarjeta);
    }

    @Test
    @Order(5)
    void aprobarExcepcionPideMotivoYYaNoSeNotifica() {
        long id = idDe("1003");
        pagina().body(Map.of("motivo", "")).post(ruta("/desconexiones/" + id + "/aprobar")).then().statusCode(400);
        pagina().body(Map.of("motivo", "Terminó su turno")).post(ruta("/desconexiones/" + id + "/aprobar"))
                .then().statusCode(200)
                .body("estado", equalTo("APROBADA"))
                .body("decididaPor", equalTo("local (sin inicio de sesión)"));
        given().get(ruta("/excepciones")).then()
                .body("find { it.tipo == 'EXCLUIR_DESCONEXIONES' }.agenteId", equalTo("1003"))
                .body("find { it.tipo == 'EXCLUIR_DESCONEXIONES' }.desconexionId", equalTo((int) id));
    }

    @Test
    @Order(6)
    void denegarNoEnviaNadaYDesdeElSiguienteReporteSeNotifica() {
        long id = idDe("1005");
        int antes = recibidosTeams.size();
        pagina().post(ruta("/desconexiones/" + id + "/denegar")).then().statusCode(200).body("estado", equalTo("DENEGADA"));
        assertEquals(antes, recibidosTeams.size(), "al denegar no se envía nada en ese momento");
        pagina().post(ruta("/desconexiones/" + id + "/denegar")).then().statusCode(400)
                .body("mensaje", containsString("ya se revisó"));
        assertEquals(0, pendientesDeEstaOperacion());

        pagina().post(ruta("/reportes")).then().statusCode(200);
        String tarjeta = recibidosTeams.get(recibidosTeams.size() - 1);
        assertTrue(tarjeta.contains("AGENTE 1005") && tarjeta.contains("lleva 50 min"), "denegada: se notifica");
        assertTrue(tarjeta.contains("AGENTE 1004"));
        assertFalse(tarjeta.contains("AGENTE 1003"), "aprobada: ya no se notifica");
    }

    @Test
    @Order(7)
    void desactivarUnaExcepcionVuelveAAlertarConLasDesconexionesDebajo() {
        long id = given().get(ruta("/excepciones")).then().extract()
                .<Integer>path("find { it.tipo == 'AMPLIAR_LIMITE' }.id").longValue();
        pagina().post(ruta("/excepciones/" + id + "/desactivar")).then().statusCode(200).body("activa", equalTo(false));
        pagina().post(ruta("/reportes")).then().statusCode(200).body("alertas", equalTo(1));
        String tarjeta = recibidosTeams.get(recibidosTeams.size() - 1);
        assertTrue(tarjeta.contains("Agentes excediendo tiempos"), tarjeta);
        assertTrue(tarjeta.indexOf("Break") < tarjeta.indexOf("🔌 Desconexiones"), "las desconexiones van debajo de los tiempos");
        assertEquals(0, pendientesDeEstaOperacion());
    }

    @Test
    @Order(8)
    void agentesDelDiaParaElegirEnUnaExcepcion() {
        given().get(ruta("/agentes-del-dia")).then().statusCode(200)
                .body("", hasSize(6))
                .body("agenteId", hasItem("1004"));
    }

    private static byte[] planta() throws Exception {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook libro = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
             java.io.ByteArrayOutputStream salida = new java.io.ByteArrayOutputStream()) {
            var hoja = libro.createSheet();
            String[] encabezado = {"Documento", "Asesor", "Supervisor", "Mail"};
            var fila0 = hoja.createRow(0);
            for (int c = 0; c < encabezado.length; c++) {
                fila0.createCell(c).setCellValue(encabezado[c]);
            }
            for (int i = 1; i <= 6; i++) {
                var fila = hoja.createRow(i);
                fila.createCell(0).setCellValue("100" + i);
                fila.createCell(1).setCellValue("Agente " + i);
                fila.createCell(2).setCellValue("Laura Coordinadora");
                fila.createCell(3).setCellValue("laura@empresa.com");
            }
            libro.write(salida);
            return salida.toByteArray();
        }
    }

    private static long idDe(String agente) {
        return given().get(ruta("/desconexiones")).then().extract()
                .<Integer>path("find { it.agenteId == '" + agente + "' }.id").longValue();
    }

    private static int pendientesDeEstaOperacion() {
        List<Integer> ops = given().get("/api/desconexiones/pendientes").then().statusCode(200).extract().path("operacionId");
        return (int) ops.stream().filter(o -> o == operacionId).count();
    }
}
