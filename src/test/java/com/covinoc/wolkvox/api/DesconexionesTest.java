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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Excepciones del día y desconexiones (CP-59 a CP-63, CP-69) con Wolkvox y Teams simulados. Las
 * desconexiones salen solo del tiempo real: quien se vio hoy y no aparece suma una ausencia por
 * reporte; con 1 o 2 se notifica y a las 3 seguidas pasa a revisión.
 */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DesconexionesTest {

    private static final String TOKEN = "token-desconexiones-5678";
    private static HttpServer simulado;
    private static final List<String> recibidosTeams = new CopyOnWriteArrayList<>();
    /** Agentes que devuelve el tiempo real simulado; cada prueba lo cambia. */
    private static volatile List<String> enTiempoReal = List.of();
    private static long operacionId;

    @BeforeAll
    static void iniciarSimulados() throws Exception {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/real_time.php", ex -> {
            StringBuilder datos = new StringBuilder();
            for (String id : enTiempoReal) {
                datos.append(datos.length() == 0 ? "" : ",").append("{\"agent_id\":\"").append(id)
                        .append("\",\"agent_name\":\"AGENTE ").append(id).append(" (9").append(id).append(")\",")
                        .append(id.equals("1001") ? "\"agent_status\":\"Break\",\"time_state_now\":\"00:40:00\"}"
                                : "\"agent_status\":\"Ready\",\"time_state_now\":\"00:01:00\"}");
            }
            responder(ex, "{\"code\":\"200\",\"error\":null,\"msg\":\"" + enTiempoReal.size()
                    + " records were found\",\"data\":[" + datos + "]}");
        });
        simulado.createContext("/teams", ex -> {
            recibidosTeams.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.sendResponseHeaders(202, -1);
            ex.close();
        });
        simulado.start();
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

    /** Genera un reporte con este tiempo real y devuelve la tarjeta que llegó a Teams (o null). */
    private static String reporte(String... conectados) {
        enTiempoReal = List.of(conectados);
        int antes = recibidosTeams.size();
        pagina().post(ruta("/reportes")).then().statusCode(200);
        return recibidosTeams.size() > antes ? recibidosTeams.get(recibidosTeams.size() - 1) : null;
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
                .post(ruta("/planta")).then().statusCode(200).body("agentes", equalTo(5));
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
                .body("nuevoLimiteSeg", equalTo(3600));
    }

    @Test
    @Order(3)
    void elPrimerReporteSoloRegistraQuienSeConecto() {
        assertNull(reporte("1001", "1002", "1003", "1004", "1005"), "sin alertas ni desconexiones no se envía nada");
        given().get(ruta("/agentes-del-dia")).then().statusCode(200).body("", hasSize(5)).body("agenteId", hasItem("1004"));
    }

    @Test
    @Order(4)
    void unoYDosReportesSinAparecerSeNotifican() {
        String t1 = reporte("1001", "1002", "1004");
        assertTrue(t1.contains("🔌 Agentes desconectados"), t1);
        assertTrue(t1.contains("AGENTE 1003") && t1.contains("AGENTE 1005"), t1);
        assertTrue(t1.contains("<at>Laura Coordinadora</at>"), "etiqueta al coordinador");
        assertFalse(t1.contains("Límite"), "la desconexión no muestra límite");
        String t2 = reporte("1001", "1002", "1004");
        assertTrue(t2.contains("AGENTE 1003") && t2.contains("AGENTE 1005"), t2);
        given().get(ruta("/desconexiones")).then().body("", hasSize(0));
    }

    @Test
    @Order(5)
    void alTercerReporteSeguidoPasaARevisionYDejaDeNotificarse() {
        pagina().post(ruta("/reportes")).then().statusCode(200); // tiempo real sin cambios: 3.er reporte sin 1003 ni 1005
        String t = recibidosTeams.get(recibidosTeams.size() - 1);
        given().get(ruta("/desconexiones")).then()
                .body("agenteId", equalTo(List.of("1003", "1005")))
                .body("estado", equalTo(List.of("PENDIENTE", "PENDIENTE")))
                .body("coordinador", equalTo(List.of("Laura Coordinadora", "Laura Coordinadora")));
        assertEquals(2, pendientesDeEstaOperacion());

        String siguiente = reporte("1001", "1002");
        assertTrue(siguiente.contains("AGENTE 1004"), "1004 lleva 1 reporte: se notifica");
        assertFalse(siguiente.contains("AGENTE 1003") || siguiente.contains("AGENTE 1005"), "en revisión: no se notifica");
        given().get(ruta("/desconexiones")).then().body("", hasSize(2));
    }

    @Test
    @Order(6)
    void aprobarPideMotivoYYaNoSeNotificaYDenegarVuelveANotificar() {
        long aprobar = idDe("1003");
        pagina().body(Map.of("motivo", "")).post(ruta("/desconexiones/" + aprobar + "/aprobar")).then().statusCode(400);
        pagina().body(Map.of("motivo", "Terminó su turno")).post(ruta("/desconexiones/" + aprobar + "/aprobar"))
                .then().statusCode(200).body("estado", equalTo("APROBADA"));
        long denegar = idDe("1005");
        int antes = recibidosTeams.size();
        pagina().post(ruta("/desconexiones/" + denegar + "/denegar")).then().statusCode(200).body("estado", equalTo("DENEGADA"));
        assertEquals(antes, recibidosTeams.size(), "al denegar no se envía nada en ese momento");
        pagina().post(ruta("/desconexiones/" + denegar + "/denegar")).then().statusCode(400)
                .body("mensaje", containsString("ya se revisó"));

        String t = reporte("1001", "1002");
        assertTrue(t.contains("AGENTE 1005"), "denegada: se notifica");
        assertFalse(t.contains("AGENTE 1003"), "aprobada: ya no se notifica");
    }

    @Test
    @Order(7)
    void siVuelveYSeVaOtraVezEsUnCasoNuevo() {
        String t = reporte("1001", "1002", "1005");
        assertTrue(t == null || !t.contains("AGENTE 1005"), "conectado otra vez");
        String t2 = reporte("1001", "1002");
        assertTrue(t2.contains("AGENTE 1005"), "nuevo caso, primer reporte: se notifica");
        given().get(ruta("/desconexiones")).then().body("findAll { it.agenteId == '1005' }.estado", equalTo(List.of("DENEGADA")));
    }

    @Test
    @Order(8)
    void desactivarUnaExcepcionVuelveAAlertarConLasDesconexionesDebajo() {
        long id = given().get(ruta("/excepciones")).then().extract()
                .<Integer>path("find { it.tipo == 'AMPLIAR_LIMITE' }.id").longValue();
        pagina().post(ruta("/excepciones/" + id + "/desactivar")).then().statusCode(200).body("activa", equalTo(false));
        enTiempoReal = List.of("1001", "1002");
        pagina().post(ruta("/reportes")).then().statusCode(200).body("alertas", equalTo(1));
        String tarjeta = recibidosTeams.get(recibidosTeams.size() - 1);
        assertTrue(tarjeta.contains("Agentes excediendo tiempos"), tarjeta);
        assertTrue(tarjeta.indexOf("Break") < tarjeta.indexOf("🔌 Desconexiones"), "las desconexiones van debajo de los tiempos");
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
            for (int i = 1; i <= 5; i++) {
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
