package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.apache.poi.ss.usermodel.Sheet;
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Campañas y exportes con Wolkvox simulado (RF-CAM, RF-EXP; CP-08 a CP-13, CP-26 a CP-33, CP-50). */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ExportesTest {

    private static final String TOKEN = "token-exportes-5678";
    private static final String CAMPANAS = """
            {"code":"200","error":null,"msg":"3 records were found","data":[
              {"campaign_id":"1021","campaign_name":"Cobranza Norte","type_campaign":"Preview","status":"Active","records":"3","skill_id":"55"},
              {"campaign_id":"1034","campaign_name":"Recaudo/Sur","type_campaign":"Predictive","status":"Active","records":"2","skill_id":"56"},
              {"campaign_id":"1050","campaign_name":"Falla","type_campaign":"Preview","status":"Active","records":"1","skill_id":""}]}""";

    private static HttpServer simulado;
    private static long operacionId;
    private static long campana1021;
    private static long campana1034;
    private static final CountDownLatch soltarLenta = new CountDownLatch(1);
    private static final CountDownLatch lentaRecibida = new CountDownLatch(1);

    private static final java.util.concurrent.atomic.AtomicInteger consultasCodigos = new java.util.concurrent.atomic.AtomicInteger();

    @BeforeAll
    static void iniciar() throws Exception {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.setExecutor(Executors.newFixedThreadPool(4));
        simulado.createContext("/api/v2/information.php", ex -> {
            if (!TOKEN.equals(ex.getRequestHeaders().getFirst("wolkvox-token"))) {
                responder(ex, 401, "{\"code\":401}");
                return;
            }
            String q = ex.getRequestURI().getRawQuery();
            if (q.equals("api=campaigns")) {
                responder(ex, 200, CAMPANAS);
            } else if (q.equals("api=activity_codes")) {
                consultasCodigos.incrementAndGet();
                // Códigos inventados; el 6 existe en los dos grupos con descripción distinta
                responder(ex, 200, """
                        {"code":"0","error":null,"msg":"3 records were found","data":[
                          {"cod_act":"500","description_cod_act":"Codigo_nuevo_wolkvox","type_code":"cod_act1"},
                          {"cod_act":"6","description_cod_act":"No_contesta_grupo1","type_code":"cod_act1"},
                          {"cod_act":"6","description_cod_act":"Volver_a_llamar_grupo2","type_code":"cod_act2"}]}""");
            } else if (q.startsWith("api=campaigns&campaign=")) {
                String id = q.substring("api=campaigns&campaign=".length());
                String una = CAMPANAS.contains("\"" + id + "\"")
                        ? "{\"code\":\"200\",\"data\":[" + CAMPANAS.lines().filter(l -> l.contains("\"campaign_id\":\"" + id + "\""))
                        .findFirst().orElseThrow().replaceAll(",$", "").replace("]}", "") + "]}"
                        : "{\"code\":\"200\",\"msg\":\"0 records were found\",\"data\":[]}";
                responder(ex, 200, una);
            } else {
                responder(ex, 400, "{}");
            }
        });
        simulado.createContext("/api/v2/campaign.php", ex -> {
            String q = ex.getRequestURI().getRawQuery();
            switch (q) {
                // Formato del servidor real: registros en "data" y total en "msg"
                case "api=campaign_15&campaign_id=1021" -> responder(ex, 200, """
                        {"code":200,"error":null,"msg":"3 records were found","data":[
                          {"nombre_cliente":"Ana","id_cliente":"00123","tel1":"3001234567","cod_act":"500","cod_act_2":"6"},
                          {"nombre_cliente":"Luis","id_cliente":"045","tel1":"3007654321","cod_act":"6","cod_act_2":"1"},
                          {"nombre_cliente":"Eva","id_cliente":"9","tel1":null}]}""");
                case "api=campaign_15&campaign_id=1034" -> responder(ex, 200, """
                        {"code":"200","total_records":"65000","campaign_id":"1034","records":[{"nombre_cliente":"Sol"}]}""");
                case "api=campaign_15&campaign_id=1050" -> responder(ex, 500, "error interno");
                case "api=campaign_15&campaign_id=1099" -> {
                    lentaRecibida.countDown();
                    try {
                        soltarLenta.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    responder(ex, 200, "{\"code\":\"200\",\"total_records\":\"0\",\"records\":[]}");
                }
                default -> responder(ex, 404, "{}");
            }
        });
        simulado.start();
    }

    @AfterAll
    static void detener() {
        soltarLenta.countDown();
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
        return given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR);
    }

    private static String ruta(String resto) {
        return "/api/operaciones/" + operacionId + resto;
    }

    private static String hoy() {
        return LocalDate.now(ZoneId.of("America/Bogota")).format(DateTimeFormatter.ofPattern("ddMMyyyy"));
    }

    private static long temporalesDeExporte() throws IOException {
        try (Stream<Path> s = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return s.map(p -> p.getFileName().toString())
                    .filter(n -> n.startsWith("exporte-") || n.startsWith("wolkvox-exporte-") || n.startsWith("exportes-"))
                    .count();
        }
    }

    @Test
    @Order(1)
    void creaLaOperacion() {
        operacionId = pagina().contentType(ContentType.JSON)
                .body(Map.of("nombre", "Exportes Prueba", "division", "ACTIVITY", "vehiculo", "X",
                        "servidorWolkvox", String.valueOf(simulado.getAddress().getPort()), "token", TOKEN))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        given().get(ruta("/campanas")).then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    @Order(2)
    void listaLasCampanasDeWolkvox() {
        given().get(ruta("/campanas/wolkvox")).then().statusCode(200)
                .body("$", hasSize(3))
                .body("[0].campaignId", equalTo("1021"))
                .body("[0].nombre", equalTo("Cobranza Norte"));
    }

    @Test
    @Order(3)
    void agregaPorIdSoloSiWolkvoxLaReconoce() {
        given().get(ruta("/campanas/wolkvox/1021")).then().statusCode(200).body("nombre", equalTo("Cobranza Norte"));
        given().get(ruta("/campanas/wolkvox/9999")).then().statusCode(404).body("mensaje", containsString("no existe en Wolkvox"));
        pagina().contentType(ContentType.JSON).body(Map.of("campaignId", "9999")).post(ruta("/campanas")).then().statusCode(404);
        pagina().contentType(ContentType.JSON).body(Map.of("campaignId", "10a")).post(ruta("/campanas")).then().statusCode(400);

        campana1021 = pagina().contentType(ContentType.JSON).body(Map.of("campaignId", "1021")).post(ruta("/campanas"))
                .then().statusCode(201)
                .body("tipo", equalTo("preview"))
                .body("skillId", equalTo("55"))
                .body("exporteHoy", nullValue())
                .extract().<Integer>path("id").longValue();
        campana1034 = pagina().contentType(ContentType.JSON).body(Map.of("campaignId", "1034")).post(ruta("/campanas"))
                .then().statusCode(201).body("tipo", equalTo("predictive")).extract().<Integer>path("id").longValue();
        pagina().contentType(ContentType.JSON).body(Map.of("campaignId", "1050")).post(ruta("/campanas")).then().statusCode(201);

        pagina().contentType(ContentType.JSON).body(Map.of("campaignId", "1021")).post(ruta("/campanas"))
                .then().statusCode(400).body("mensaje", containsString("ya está registrada"));
        given().get(ruta("/campanas/wolkvox")).then().statusCode(200).body("$", hasSize(0));
    }

    @Test
    @Order(4)
    void exportaUnaCampanaEnExcelConElNombreEstandar() throws Exception {
        long antes = temporalesDeExporte();
        Response r = pagina().post(ruta("/campanas/" + campana1021 + "/exporte"));
        r.then().statusCode(200)
                .header("X-Exporte-Registros", "3")
                .header("X-Exporte-Total", "3")
                .header("X-Exporte-Incompleto", "false");
        String nombre = URLDecoder.decode(r.header("X-Exporte-Archivo"), StandardCharsets.UTF_8);
        assertEquals("1021-preview-Cobranza Norte-" + hoy() + ".xlsx", nombre);
        assertTrue(r.header("Content-Disposition").contains("filename*=UTF-8''1021-preview-Cobranza%20Norte-"));

        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(r.asByteArray()))) {
            Sheet hoja = libro.getSheetAt(0);
            assertEquals(4, hoja.getPhysicalNumberOfRows());
            assertEquals("NOMBRE", hoja.getRow(0).getCell(0).getStringCellValue());
            // Preview: encabezado de 46 columnas, termina en COMENTARIOSACUMULADOS
            assertEquals(46, hoja.getRow(0).getLastCellNum());
            assertEquals("COMENTARIOSACUMULADOS", hoja.getRow(0).getCell(45).getStringCellValue());
            assertEquals("00123", hoja.getRow(1).getCell(3).getStringCellValue());
            // DESC1 y DESC2 con los códigos de actividad de Wolkvox (cada uno de su grupo)
            int desc1 = -1;
            int desc2 = -1;
            for (int c = 0; c < 46; c++) {
                String t = hoja.getRow(0).getCell(c).getStringCellValue();
                desc1 = t.equals("DESC1") ? c : desc1;
                desc2 = t.equals("DESC2") ? c : desc2;
            }
            assertEquals("Codigo_nuevo_wolkvox", hoja.getRow(1).getCell(desc1).getStringCellValue());
            assertEquals("Volver_a_llamar_grupo2", hoja.getRow(1).getCell(desc2).getStringCellValue());
            assertEquals("No_contesta_grupo1", hoja.getRow(2).getCell(desc1).getStringCellValue());
            assertEquals("Fallecido", hoja.getRow(2).getCell(desc2).getStringCellValue(), "si Wolkvox no lo tiene, el archivo de respaldo");
            assertEquals("", hoja.getRow(3).getCell(desc1).getStringCellValue());
        }
        assertEquals(antes, temporalesDeExporte(), "no debe quedar copia del exporte en el servidor");

        given().get(ruta("/campanas")).then().statusCode(200)
                .body("find { it.campaignId == '1021' }.exporteHoy.registros", equalTo(3))
                .body("find { it.campaignId == '1021' }.exporteHoy.resultado", equalTo("COMPLETO"))
                .body("find { it.campaignId == '1034' }.exporteHoy", nullValue());
    }

    @Test
    @Order(5)
    void avisaCuandoElExportePuedeEstarIncompleto() {
        Response r = pagina().post(ruta("/campanas/" + campana1034 + "/exporte"));
        r.then().statusCode(200).header("X-Exporte-Incompleto", "true").header("X-Exporte-Total", "65000");
        assertEquals("1034-predictive-Recaudo_Sur-" + hoy() + ".xlsx",
                URLDecoder.decode(r.header("X-Exporte-Archivo"), StandardCharsets.UTF_8));
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(r.asByteArray()))) {
            Sheet hoja = libro.getSheetAt(0);
            assertEquals(51, hoja.getRow(0).getLastCellNum(), "predictive sigue con las 51 columnas");
            assertEquals("HISTORY_TEL", hoja.getRow(0).getCell(50).getStringCellValue());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
        given().get(ruta("/campanas")).then()
                .body("find { it.campaignId == '1034' }.exporteHoy.resultado", equalTo("INCOMPLETO"));
    }

    @Test
    @Order(6)
    void errorDeWolkvoxNoEntregaArchivoYQuedaRegistrado() throws Exception {
        long antes = temporalesDeExporte();
        long id1050 = given().get(ruta("/campanas")).then().extract().<Integer>path("find { it.campaignId == '1050' }.id").longValue();
        pagina().post(ruta("/campanas/" + id1050 + "/exporte")).then().statusCode(400)
                .contentType(ContentType.JSON)
                .body("mensaje", containsString("error interno"))
                // La referencia que ve la persona es la misma que queda en el log
                .body("mensaje", containsString("(referencia EXP-"));
        given().get(ruta("/campanas")).then()
                .body("find { it.campaignId == '1050' }.exporteHoy.resultado", equalTo("ERROR"))
                .body("find { it.campaignId == '1050' }.exporteHoy.mensaje", containsString("referencia EXP-"));
        assertEquals(antes, temporalesDeExporte());
    }

    @Test
    @Order(7)
    void exportarTodasEntregaUnZipYResumeLasFallas() throws Exception {
        long antes = temporalesDeExporte();
        Response r = pagina().post(ruta("/exportes/todas"));
        r.then().statusCode(200).contentType("application/zip");
        assertTrue(!r.header("X-Exporte-Resumen").contains("+"), "la página decodifica con decodeURIComponent: espacios como %20");
        String resumen = URLDecoder.decode(r.header("X-Exporte-Resumen"), StandardCharsets.UTF_8);
        assertTrue(resumen.contains("\"campaignId\":\"1050\"") && resumen.contains("\"resultado\":\"ERROR\""), resumen);

        List<String> nombres = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(r.asByteArray()))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                nombres.add(e.getName());
            }
        }
        assertEquals(2, nombres.size(), "la campaña con error no va en el .zip");
        assertTrue(nombres.contains("1021-preview-Cobranza Norte-" + hoy() + ".xlsx"), nombres.toString());
        assertTrue(nombres.contains("1034-predictive-Recaudo_Sur-" + hoy() + ".xlsx"), nombres.toString());
        assertEquals(antes, temporalesDeExporte());

        // El panel muestra cuántas campañas van exportadas hoy (la que falló no cuenta)
        given().get("/api/operaciones/" + operacionId).then().statusCode(200)
                .body("campanas.total", equalTo(3))
                .body("campanas.exportadasHoy", equalTo(2));
    }

    @Test
    @Order(8)
    void losCodigosDeActividadSeConsultanUnaVezAlDia() {
        // Ya hubo un exporte individual, uno con error y un "Exportar todas": una sola consulta en el día
        assertEquals(1, consultasCodigos.get());
        pagina().post(ruta("/campanas/" + campana1021 + "/exporte")).then().statusCode(200);
        assertEquals(1, consultasCodigos.get());
    }

    @Test
    @Order(9)
    void noSePuedePedirElMismoExporteDosVeces() throws Exception {
        long lenta = agregarCampanaLenta();
        CompletableFuture<Integer> primero = CompletableFuture.supplyAsync(
                () -> pagina().post(ruta("/campanas/" + lenta + "/exporte")).statusCode());
        assertTrue(lentaRecibida.await(10, TimeUnit.SECONDS));
        pagina().post(ruta("/campanas/" + lenta + "/exporte")).then().statusCode(409)
                .body("mensaje", containsString("Ya se está generando"));
        soltarLenta.countDown();
        assertEquals(200, primero.get(20, TimeUnit.SECONDS));
    }

    private static long agregarCampanaLenta() {
        // La campaña lenta no está en la lista simulada: se registra directamente en la base de pruebas.
        return io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().call(() -> {
            var c = new com.covinoc.wolkvox.persistencia.Campana();
            c.operacionId = operacionId;
            c.campaignId = "1099";
            c.nombre = "Lenta";
            c.tipoWolkvox = "Preview";
            c.consultadaEn = java.time.LocalDateTime.now();
            c.agregadaEn = c.consultadaEn;
            c.agregadaPor = "prueba";
            c.persist();
            return c.id;
        });
    }

    @Test
    @Order(10)
    void quitarUnaCampanaNoLaBorraDeWolkvox() {
        pagina().delete(ruta("/campanas/" + campana1034)).then().statusCode(204);
        given().get(ruta("/campanas/wolkvox")).then().statusCode(200).body("campaignId", org.hamcrest.Matchers.hasItem("1034"));
        pagina().delete(ruta("/campanas/" + campana1034)).then().statusCode(404);
    }

    @Test
    @Order(11)
    void eliminarLaOperacionBorraSusCampanas() {
        pagina().delete("/api/operaciones/" + operacionId).then().statusCode(204);
        given().get(ruta("/campanas")).then().statusCode(404);
    }
}
