package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.cargue.FormatoBase;
import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Flujo completo del cargue y la bitácora por la API, con Wolkvox falso. Datos inventados. */
@QuarkusTest
class CargueTest {

    private static HttpServer simulado;
    private static final List<String> pedidos = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void iniciar() throws IOException {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/campaign.php", CargueTest::responder);
        simulado.start();
    }

    @AfterAll
    static void detener() {
        simulado.stop(0);
        QuarkusTransaction.requiringNew().run(() -> {
            AjustesBitacora a = AjustesBitacora.actuales();
            a.carpetaExportes = null;
            a.pausaSegundos = AjustesBitacora.PAUSA_POR_DEFECTO;
        });
    }

    private static void responder(HttpExchange ex) throws IOException {
        String q = ex.getRequestURI().getRawQuery();
        String cuerpo = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        pedidos.add(ex.getRequestMethod() + " " + q + " " + (q.contains("recall") ? cuerpo : ""));
        String r;
        if (q.startsWith("api=add_record")) {
            int n = cuerpo.split("\"customer_name\"", -1).length - 1;
            r = "{\"code\":200,\"msg\":\"ok\",\"total_registers\":" + n + "}";
        } else if (q.startsWith("api=recall_records")) {
            r = "{\"code\":\"200\",\"error\":null,\"data\":{\"affected_records\":\"1\"}}";
        } else {
            r = """
                    {"code":200,"error":null,"msg":"2 records were found","data":[
                      {"customer_name":"CLIENTE 0","result":"ANSWER","cod_act":"500"},
                      {"customer_name":"CLIENTE 1","result":"CLEAN"}]}""";
        }
        byte[] b = r.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(200, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    private static RequestSpecification pagina() {
        return given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON);
    }

    private static void base(Path carpeta, String nombre, String tel) throws IOException {
        StringBuilder sb = new StringBuilder(String.join(";", FormatoBase.PREDICTIVA.columnas())).append("\r\n");
        for (int i = 0; i < 2; i++) {
            List<String> v = new ArrayList<>();
            for (String c : FormatoBase.PREDICTIVA.columnas()) {
                v.add(c.equals("customer_name") ? "CLIENTE " + i : c.equals("tel1") ? tel : "");
            }
            sb.append(String.join(";", v)).append("\r\n");
        }
        Files.writeString(carpeta.resolve(nombre), sb.toString());
    }

    @Test
    void flujoCompleto() throws Exception {
        Path bases = Files.createTempDirectory("bases-api");
        Path exportes = Files.createTempDirectory("exportes-api");
        base(bases, "BUENA.csv", "9573001112233");
        base(bases, "MALA.csv", "3001112233");

        long op = pagina().body(Map.of("nombre", "Cargue Api " + System.nanoTime(), "division", "ACTIVITY", "vehiculo", "X",
                        "servidorWolkvox", String.valueOf(simulado.getAddress().getPort()), "token", "token-prueba-api"))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        long campana = QuarkusTransaction.requiringNew().call(() -> {
            Campana c = new Campana();
            c.operacionId = op;
            c.campaignId = "7301";
            c.nombre = "CAMPANA API";
            c.tipoWolkvox = "predictive";
            c.agregadaPor = "prueba";
            c.agregadaEn = LocalDateTime.now();
            c.consultadaEn = LocalDateTime.now();
            c.persist();
            return c.id;
        });

        // Ajustes
        pagina().body(Map.of("pausaSegundos", 2)).put("/api/bitacora/ajustes").then().statusCode(400)
                .body("mensaje", containsString("entre 5 y 300"));
        pagina().body(Map.of("carpetaSalida", "/no/existe/salida", "pausaSegundos", 30)).put("/api/bitacora/ajustes").then().statusCode(400);
        pagina().body(Map.of("carpetaExportes", exportes.toString(), "pausaSegundos", 30)).put("/api/bitacora/ajustes").then()
                .statusCode(200).body("carpetaExportes", equalTo(exportes.toString()));
        QuarkusTransaction.requiringNew().run(() -> AjustesBitacora.actuales().pausaSegundos = 0);

        // Marcación y campaña activa
        pagina().body(Map.of("tipo", "OTRA")).put("/api/operaciones/" + op + "/campanas/" + campana + "/marcacion").then().statusCode(400);
        pagina().body(Map.of("tipo", "robot")).put("/api/operaciones/" + op + "/campanas/" + campana + "/marcacion").then()
                .statusCode(200).body("tipoMarcacion", equalTo("ROBOT"));

        // Carpeta y bases
        String ruta = "/api/operaciones/" + op + "/cargue";
        given().get(ruta).then().statusCode(200).body("aviso", containsString("Escoge la carpeta"));
        pagina().body(Map.of("carpeta", "/no/existe")).put(ruta + "/carpeta").then().statusCode(400);
        pagina().body(Map.of("carpeta", bases.toString())).put(ruta + "/carpeta").then().statusCode(200)
                .body("bases", hasSize(2))
                .body("bases[0].archivo", equalTo("BUENA.csv"))
                .body("bases[0].cargable", equalTo(true))
                .body("bases[1].cargable", equalTo(false));

        // Cargar la mala: 400; la buena: queda CARGADA
        pagina().body(Map.of("bases", List.of(Map.of("archivo", "MALA.csv", "campanaId", campana, "horaInicio", "08:00",
                "horaFinal", "17:00")))).post(ruta).then().statusCode(400);
        pagina().body(Map.of("bases", List.of(Map.of("archivo", "BUENA.csv", "campanaId", campana, "horaInicio", "08:00",
                "horaFinal", "17:00")))).post(ruta).then().statusCode(200);
        String estado = "";
        for (int i = 0; i < 100 && !estado.equals("CARGADA"); i++) {
            Thread.sleep(100);
            estado = given().get(ruta).then().statusCode(200).extract().path("filasHoy[0].estadoCargue");
        }
        assertEquals("CARGADA", estado);
        given().get(ruta).then().body("filasHoy[0].registrosCargados", equalTo(2))
                .body("filasHoy[0].estrategiaMarcacion", equalTo("ROBOT"))
                .body("filasHoy[0].troncal", equalTo("957"));
        given().get("/api/operaciones/" + op).then().statusCode(200).body("carguesHoy", equalTo(1));
        assertTrue(pedidos.stream().anyMatch(p -> p.startsWith("POST api=add_record&type_campaign=predictive&campaign_id=7301&campaign_status=stop")),
                pedidos.toString());

        // Remarcar: 8 PUT
        pagina().body(Map.of("campanaId", campana)).post("/api/bitacora/remarcar").then().statusCode(200)
                .body("remarcados", equalTo(8)).body("fallidos", hasSize(0));
        assertEquals(8, pedidos.stream().filter(p -> p.startsWith("PUT api=recall_records&campaign_id=7301")).count());
        assertTrue(pedidos.stream().anyMatch(p -> p.endsWith("{\"field\":\"Cod_Machine\",\"value\":\"NO-ANSWER\"}")));

        // Observación y vista del día
        pagina().body(Map.of("campanaId", campana, "texto", "Base de prueba")).put("/api/bitacora/observacion").then().statusCode(204);
        given().get("/api/bitacora").then().statusCode(200)
                .body("filas.campanaId", hasItem((int) campana))
                .body("activas.campaignId", hasItem("7301"));

        // Cierre del día de esa campaña
        pagina().body(Map.of("campanas", List.of(campana))).post("/api/bitacora/cierre").then().statusCode(200)
                .body("[0].gestionados", equalTo(1)).body("[0].error", equalTo(null));
        try (var s = Files.list(exportes)) {
            assertEquals(1, s.count());
        }
        given().get(ruta).then().body("filasHoy[0].descargaInforme", equalTo("OK"))
                .body("filasHoy[0].totalGestionado", equalTo(1))
                .body("filasHoy[0].remarcaciones", equalTo(1))
                .body("filasHoy[0].observacion", equalTo("Base de prueba"));

        // Explorador de carpetas
        given().queryParam("ruta", bases.toString()).get("/api/carpetas").then().statusCode(200)
                .body("archivos.nombre", hasItem("BUENA.csv"));
        given().queryParam("ruta", "/no/existe").get("/api/carpetas").then().statusCode(400);
        given().get("/api/carpetas").then().statusCode(200).body("carpetas.size()", org.hamcrest.Matchers.greaterThan(0));
    }
}
