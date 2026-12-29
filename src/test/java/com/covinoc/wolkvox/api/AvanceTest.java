package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Avance de campañas preview (Excel y tabla en Teams) con Wolkvox y Teams simulados; datos inventados. */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AvanceTest {

    private static final String TOKEN = "token-avance-5678";
    private static final String CAMPANAS = """
            {"code":"200","error":null,"msg":"3 records were found","data":[
              {"campaign_id":"2001","campaign_name":"Mora Asignada","type_campaign":"Preview","status":"Active","records":"6","skill_id":"55"},
              {"campaign_id":"2002","campaign_name":"Recupera Free","type_campaign":"Preview","status":"Active","records":"4","skill_id":"55"},
              {"campaign_id":"2003","campaign_name":"Predictiva","type_campaign":"Predictive","status":"Active","records":"1","skill_id":"55"}]}""";

    private static HttpServer simulado;
    private static final List<String> recibidosTeams = new CopyOnWriteArrayList<>();
    private static long operacionId;
    private static long asignada;
    private static long free;

    @BeforeAll
    static void iniciar() throws Exception {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/information.php", ex -> {
            String q = ex.getRequestURI().getRawQuery();
            String id = q.startsWith("api=campaigns&campaign=") ? q.substring("api=campaigns&campaign=".length()) : null;
            responder(ex, 200, id == null ? CAMPANAS : "{\"code\":\"200\",\"data\":[" + CAMPANAS.lines()
                    .filter(l -> l.contains("\"campaign_id\":\"" + id + "\"")).findFirst().orElseThrow()
                    .replaceAll(",$", "").replace("]}", "") + "]}");
        });
        simulado.createContext("/api/v2/campaign.php", ex -> {
            String q = ex.getRequestURI().getRawQuery();
            switch (q) {
                // Asignada: los CLEAN ya traen agente
                case "api=campaign_15&campaign_id=2001" -> responder(ex, 200, """
                        {"code":200,"error":null,"msg":"6 records were found","data":[
                          {"customer_name":"Cliente A","agent_id":"1001","cod_act":"116","result":"116"},
                          {"customer_name":"Cliente B","agent_id":"1001","cod_act":"","result":"CLEAN"},
                          {"customer_name":"Cliente C","agent_id":"1002","cod_act":"","result":"CLEAN"},
                          {"customer_name":"Cliente D","agent_id":"1002","cod_act":"","result":"CLEAN"},
                          {"customer_name":"Cliente E","agent_id":"1002","cod_act":"","result":"CLEAN"},
                          {"customer_name":"Cliente F","agent_id":"9999","cod_act":"6","result":"6"}]}""");
                // Free: los CLEAN no tienen agente
                case "api=campaign_15&campaign_id=2002" -> responder(ex, 200, """
                        {"code":200,"error":null,"msg":"4 records were found","data":[
                          {"customer_name":"Cliente G","agent_id":"","cod_act":"","result":"CLEAN"},
                          {"customer_name":"Cliente H","agent_id":"1003","cod_act":"9","result":"9"},
                          {"customer_name":"Cliente I","agent_id":"1003","cod_act":"116","result":"116"},
                          {"customer_name":"Cliente J","agent_id":"1001","cod_act":"6","result":"6"}]}""");
                default -> responder(ex, 404, "{}");
            }
        });
        simulado.createContext("/teams", ex -> {
            recibidosTeams.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            ex.sendResponseHeaders(202, -1);
            ex.close();
        });
        simulado.start();
    }

    @AfterAll
    static void detener() {
        simulado.stop(0);
    }

    private static void responder(HttpExchange ex, int status, String cuerpo) throws IOException {
        byte[] b = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(b);
        }
    }

    private static RequestSpecification pagina() {
        return given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON);
    }

    private static String ruta(String resto) {
        return "/api/operaciones/" + operacionId + resto;
    }

    @Test
    @Order(1)
    void preparaOperacionPlantaYCampanas() throws Exception {
        String puerto = String.valueOf(simulado.getAddress().getPort());
        operacionId = pagina().body(Map.of("nombre", "Avance Prueba", "division", "SEP", "vehiculo", "SUR",
                        "servidorWolkvox", puerto, "token", TOKEN, "webhookTeams", "http://localhost:" + puerto + "/teams",
                        "periodicidadMinutos", 30, "enviarTeams", true))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR)
                .multiPart("archivo", "planta.xlsx", planta(), "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .multiPart("columnaId", "Documento").multiPart("columnaNombre", "Asesor")
                .multiPart("columnaCoordinador", "Supervisor").multiPart("columnaCorreo", "Mail")
                .post(ruta("/planta")).then().statusCode(200);
        asignada = pagina().body(Map.of("campaignId", "2001")).post(ruta("/campanas")).then().statusCode(201)
                .extract().<Integer>path("id").longValue();
        free = pagina().body(Map.of("campaignId", "2002")).post(ruta("/campanas")).then().statusCode(201)
                .extract().<Integer>path("id").longValue();
        pagina().body(Map.of("campaignId", "2003")).post(ruta("/campanas")).then().statusCode(201);
    }

    @Test
    @Order(2)
    void soloMuestraLasPreviewYPorDefectoDetecta() {
        given().get(ruta("/avance")).then().statusCode(200)
                .body("campanas", hasSize(2))
                .body("campanas.campaignId", equalTo(List.of("2001", "2002")))
                .body("campanas.modo", equalTo(List.of("DETECTAR", "DETECTAR")))
                .body("automatico", equalTo(false))
                .body("hayEnlaceAlertas", equalTo(true));
    }

    @Test
    @Order(3)
    void excelDeUnaCampanaAsignada() throws Exception {
        Response r = pagina().body(Map.of("campanas", List.of(asignada))).post(ruta("/avance/excel"));
        r.then().statusCode(200);
        String nombre = URLDecoder.decode(r.header("X-Exporte-Archivo"), StandardCharsets.UTF_8);
        assertTrue(nombre.startsWith("Avance-preview-2001-Mora Asignada-"), nombre);
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(r.asByteArray()))) {
            assertFalse(libro.getSheetName(1).equals("Free"), "solo asignadas");
            XSSFSheet hoja = libro.getSheet("Asignadas");
            DataFormatter f = new DataFormatter();
            // Resumen por coordinador: % de su campaña y total (gestionados / clientes)
            assertEquals(List.of("COORDINADOR", "2001 Mora Asignada", "TOTAL"), fila(hoja, 3, f).subList(1, 4));
            assertEquals(List.of("Laura Coordinadora", "20%", "20%"), fila(hoja, 4, f).subList(1, 4));
            assertEquals(List.of("Sin planta", "100%", "100%"), fila(hoja, 5, f).subList(1, 4));
            assertEquals(List.of("TOTAL", "33%", "33%"), fila(hoja, 6, f).subList(1, 4));
            // Detalle: una fila por agente y campaña, por coordinador y nombre
            assertEquals(List.of("ID", "AGENTE", "COORD", "CAMPAÑA", "CLIENTES", "GESTIONADOS", "% DE GESTIÓN", "SIN GESTIONAR"),
                    fila(hoja, 8, f));
            assertEquals(List.of("1001", "Agente 1", "Laura Coordinadora", "2001 Mora Asignada", "2", "1", "50%", "1"), fila(hoja, 9, f));
            assertEquals(List.of("1002", "Agente 2", "Laura Coordinadora", "2001 Mora Asignada", "3", "0", "0%", "3"), fila(hoja, 10, f));
            assertEquals(List.of("9999", "", "Sin planta", "2001 Mora Asignada", "1", "1", "100%", "0"), fila(hoja, 11, f));
            assertEquals(1, hoja.getTables().size(), "el detalle es una tabla con filtros");
        }
    }

    @Test
    @Order(4)
    void elModoElegidoSeGuardaYSeValidaLaConfiguracion() {
        pagina().body(Map.of("cadaMinutos", 7)).put(ruta("/avance")).then().statusCode(400)
                .body("errores[0]", containsString("15 minutos"));
        pagina().body(Map.of("horaInicio", "19:00", "horaFin", "07:00")).put(ruta("/avance")).then().statusCode(400)
                .body("errores[0]", containsString("posterior"));
        pagina().body(Map.of("automatico", true)).put(ruta("/avance")).then().statusCode(400)
                .body("mensaje", containsString("al menos una campaña"));
        pagina().body(Map.of("automatico", true, "cadaMinutos", 30, "horaInicio", "06:30", "horaFin", "20:00",
                        "campanas", List.of(Map.of("id", asignada, "enAvance", true, "modo", "DETECTAR"),
                                Map.of("id", free, "enAvance", true, "modo", "FREE"))))
                .put(ruta("/avance")).then().statusCode(200)
                .body("automatico", equalTo(true))
                .body("cadaMinutos", equalTo(30))
                .body("horaInicio", equalTo("06:30"))
                .body("proximoEnvio", org.hamcrest.Matchers.notNullValue())
                .body("campanas.enAvance", equalTo(List.of(true, true)))
                .body("campanas.modo", equalTo(List.of("DETECTAR", "FREE")));
    }

    @Test
    @Order(5)
    void enviarAvanceGeneralATeamsConLaTabla() {
        int antes = recibidosTeams.size();
        pagina().body(Map.of()).post(ruta("/avance/teams")).then().statusCode(200)
                .body("mensajes", equalTo(1))
                .body("campanas", equalTo(2));
        assertEquals(antes + 1, recibidosTeams.size());
        String tarjeta = recibidosTeams.get(recibidosTeams.size() - 1);
        assertTrue(tarjeta.contains("Avance preview") && tarjeta.contains("\"type\":\"Table\""), tarjeta);
        assertTrue(tarjeta.contains("Por coordinador"), tarjeta);
        assertFalse(tarjeta.contains("Bases asignadas") || tarjeta.contains("Agente 3"), "el detalle por asesor va en el Excel");
        assertFalse(tarjeta.contains("Cliente"), "no van datos de clientes");
        given().get(ruta("/avance")).then().body("ultimoResultado", containsString("Enviado: 1 mensaje(s), 2 campaña(s)"));
    }

    @Inject
    com.covinoc.wolkvox.avance.ProgramadorAvance programador;

    @Test
    @Order(6)
    void alLlegarLaHoraSeEnviaSolo() throws Exception {
        java.time.LocalDateTime proximo = java.time.LocalDateTime.parse(
                given().get(ruta("/avance")).then().extract().<String>path("proximoEnvio"));
        int antes = recibidosTeams.size();
        programador.revisarEn(proximo.minusSeconds(1));
        Thread.sleep(300);
        assertEquals(antes, recibidosTeams.size(), "antes de la hora no se envía");
        programador.revisarEn(proximo);
        for (int i = 0; i < 100 && recibidosTeams.size() == antes; i++) {
            Thread.sleep(100);
        }
        assertEquals(antes + 1, recibidosTeams.size(), "a la hora se envía el avance general");
        assertTrue(recibidosTeams.get(recibidosTeams.size() - 1).contains("Avance preview"));
        java.time.LocalDateTime siguiente = java.time.LocalDateTime.parse(
                given().get(ruta("/avance")).then().extract().<String>path("proximoEnvio"));
        assertTrue(siguiente.isAfter(proximo), "queda programado el siguiente");
    }

    @Test
    @Order(7)
    void enlacePropioDelAvanceYErrorDeTeamsQuedaRegistrado() {
        String puerto = String.valueOf(simulado.getAddress().getPort());
        pagina().body(Map.of("enlace", "http://localhost:" + puerto + "/no-existe")).put(ruta("/avance")).then().statusCode(200)
                .body("enlacePropio", equalTo(true));
        pagina().body(Map.of("campanas", List.of(free))).post(ruta("/avance/teams")).then().statusCode(400)
                .body("mensaje", containsString("404"));
        given().get(ruta("/avance")).then().body("ultimoResultado", containsString("Error"));
        pagina().body(Map.of("quitarEnlace", true)).put(ruta("/avance")).then().statusCode(200)
                .body("enlacePropio", equalTo(false));
        pagina().body(Map.of("automatico", false)).put(ruta("/avance")).then().statusCode(200);
    }

    @Test
    @Order(8)
    void editorDelMensaje() {
        // De fábrica, ayuda y coordinadores de la planta
        given().get(ruta("/avance/plantilla")).then().statusCode(200)
                .body("modo", equalTo("VISUAL")).body("envio", equalTo("UNO")).body("bloques.size()", equalTo(4));
        given().get(ruta("/avance/plantilla/ayuda")).then().statusCode(200)
                .body("campos.ASESORES.variable", org.hamcrest.Matchers.hasItem("porcentaje"));
        given().get(ruta("/avance/coordinadores")).then().statusCode(200)
                .body("", equalTo(List.of("Laura Coordinadora", "Sin planta")));

        // Vista previa con datos de ejemplo y error claro si la plantilla está mal
        Map<String, Object> plantilla = new java.util.HashMap<>(Map.of("envio", "POR_COORDINADOR",
                "coordinadores", List.of("Laura Coordinadora"), "titulo", "Avance de {operacion}",
                "colores", "FIJO", "rojoHasta", 20, "amarilloHasta", 50));
        // La vista previa usa los coordinadores reales (asesores inventados): sale el mensaje de Laura
        pagina().body(plantilla).post(ruta("/avance/plantilla/vista-previa")).then().statusCode(200)
                .body("tarjetas.size()", equalTo(1))
                .body("tarjetas[0].body[2].text", equalTo("Coordinador: <at>Laura Coordinadora</at>"));
        pagina().body(Map.of("colores", "FIJO", "rojoHasta", 60, "amarilloHasta", 50))
                .post(ruta("/avance/plantilla/vista-previa")).then().statusCode(400)
                .body(containsString("rojo por debajo del amarillo"));
        pagina().body(Map.of("modo", "AVANZADO", "jsonAvanzado", "{ roto"))
                .put(ruta("/avance/plantilla")).then().statusCode(400).body(containsString("El JSON tiene un error"));

        // Guardar: un mensaje por coordinador, solo Laura, y enviar el avance real
        pagina().body(plantilla).put(ruta("/avance/plantilla")).then().statusCode(200)
                .body("envio", equalTo("POR_COORDINADOR")).body("coordinadores", equalTo(List.of("Laura Coordinadora")));
        int antes = recibidosTeams.size();
        pagina().body(Map.of("campanas", List.of(asignada))).post(ruta("/avance/teams")).then().statusCode(200)
                .body("mensajes", equalTo(1));
        String recibido = recibidosTeams.get(recibidosTeams.size() - 1);
        assertEquals(antes + 1, recibidosTeams.size());
        assertTrue(recibido.contains("Coordinador: <at>Laura Coordinadora</at>"), recibido);
        assertTrue(recibido.contains("\"id\":\"laura@empresa.com\""), "queda etiquetada");
        assertTrue(recibido.contains("Avance de Cobranza Preview") || recibido.contains("Avance de "), recibido);
        assertTrue(!recibido.contains("9999"), "el agente sin planta no va en el mensaje de Laura");

        // Prueba con datos de ejemplo: no etiqueta a nadie
        int antesPrueba = recibidosTeams.size();
        pagina().body(PLANTILLA_FABRICA).post(ruta("/avance/plantilla/prueba")).then().statusCode(200).body("ok", equalTo(true));
        String prueba = recibidosTeams.get(antesPrueba);
        assertTrue(prueba.contains("PRUEBA") && prueba.contains("\"entities\":[]"), prueba);

        // Volver al diseño de fábrica
        pagina().body(PLANTILLA_FABRICA).put(ruta("/avance/plantilla")).then().statusCode(200).body("envio", equalTo("UNO"));
    }

    private static final Map<String, Object> PLANTILLA_FABRICA = Map.of("modo", "VISUAL");

    private static List<String> fila(XSSFSheet hoja, int r, DataFormatter f) {
        List<String> valores = new java.util.ArrayList<>();
        for (int c = 0; c < 8; c++) {
            valores.add(f.formatCellValue(hoja.getRow(r).getCell(c)));
        }
        return valores;
    }

    private static byte[] planta() throws Exception {
        try (XSSFWorkbook libro = new XSSFWorkbook(); java.io.ByteArrayOutputStream salida = new java.io.ByteArrayOutputStream()) {
            var hoja = libro.createSheet();
            String[] encabezado = {"Documento", "Asesor", "Supervisor", "Mail"};
            var fila0 = hoja.createRow(0);
            for (int c = 0; c < encabezado.length; c++) {
                fila0.createCell(c).setCellValue(encabezado[c]);
            }
            for (int i = 1; i <= 3; i++) {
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
}
