package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.ByteArrayOutputStream;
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
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recorre la aplicación como lo haría la página, con Wolkvox y Teams simulados. */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlujoCompletoTest {

    private static final String TOKEN = "token-super-secreto-1234";
    private static final String AGENTES = """
            {"code":200,"error":null,"msg":"Ok","data":[
              {"agent_id":"1001","agent_name":"Ana Gómez","agent_status":"Break","time_state_now":"00:22:41","acw_time":"00:05:00"},
              {"agent_id":"1002","agent_name":"Luis Pérez","agent_status":"Ready","time_state_now":"00:00:35","acw_time":"00:41:10"},
              {"agent_id":"1005","agent_name":"Sofía Torres","agent_status":"Break","time_state_now":"00:31:02","acw_time":"00:01:00"}]}""";

    private static HttpServer simulado;
    private static final List<String> recibidosTeams = new CopyOnWriteArrayList<>();
    private static long operacionId;

    @BeforeAll
    static void iniciarSimulados() throws Exception {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/real_time.php", ex -> {
            boolean ok = TOKEN.equals(ex.getRequestHeaders().getFirst("wolkvox-token"));
            byte[] cuerpo = (ok ? AGENTES : "{\"code\":401,\"error\":\"Unauthorized\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(ok ? 200 : 401, cuerpo.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(cuerpo);
            }
        });
        // Consulta de skills simulada: ?skill=X devuelve sus agentes, ?agente=N sus skills
        simulado.createContext("/skills", ex -> {
            String consulta = ex.getRequestURI().getRawQuery();
            String json = !TOKEN.equals(ex.getRequestHeaders().getFirst("wolkvox-token")) ? "{\"code\":401}"
                    : consulta.equals("skill=Soporte") ? "{\"code\":200,\"data\":[{\"agent_id\":\"1005\"}]}"
                    : consulta.equals("agente=1001") ? "{\"code\":200,\"data\":[{\"skill_name\":\"Ventas\"}]}"
                    : consulta.equals("agente=1002") ? "{\"code\":200,\"data\":[{\"skill_name\":\"Retención\"}]}"
                    : "{\"code\":200,\"data\":[]}";
            byte[] cuerpo = json.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(cuerpo);
            }
        });
        // Login - Logout: los mismos agentes del tiempo real (nadie desconectado)
        simulado.createContext("/api/v2/reports_manager.php", ex -> {
            String json = """
                    {"code":"200","error":null,"msg":"3 records were found","data":[
                      {"agent_name":"Ana Gómez","agent_id":"1001","agent_dni":"1","date":"2026-01-01","login":"2026-01-01 07:00:00","logout":"2026-01-01 07:30:00","login_time":"00:30:00"},
                      {"agent_name":"Luis Pérez","agent_id":"1002","agent_dni":"2","date":"2026-01-01","login":"2026-01-01 07:00:00","logout":"2026-01-01 07:30:00","login_time":"00:30:00"},
                      {"agent_name":"Sofía Torres","agent_id":"1005","agent_dni":"5","date":"2026-01-01","login":"2026-01-01 07:00:00","logout":"2026-01-01 07:30:00","login_time":"00:30:00"}]}""";
            byte[] cuerpo = json.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, cuerpo.length);
            try (OutputStream out = ex.getResponseBody()) {
                out.write(cuerpo);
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
    static void detenerSimulados() {
        simulado.stop(0);
    }

    private static String puerto() {
        return String.valueOf(simulado.getAddress().getPort());
    }

    private static RequestSpecification pagina() {
        return given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR);
    }

    @Test
    @Order(0)
    void enLocalNoHayInicioDeSesion() {
        given().get("/api/sesion").then().statusCode(200)
                .body("loginActivo", equalTo(false))
                .body("urlSalir", equalTo(null));
        given().get("/q/health").then().statusCode(200);
    }

    @Test
    @Order(1)
    void sinLaCabeceraDeSeguridadSeRechazanLosCambios() {
        given().contentType(ContentType.JSON).body(Map.of("nombre", "X"))
                .post("/api/operaciones").then().statusCode(403);
    }

    @Test
    @Order(2)
    void validaLosDatosDeLaOperacion() {
        pagina().contentType(ContentType.JSON)
                .body(Map.of("nombre", "V", "servidorWolkvox", "evil.com/x", "periodicidadMinutos", 7,
                        "webhookTeams", "https://ejemplo.com/hook"))
                .post("/api/operaciones")
                .then().statusCode(400)
                .body("errores", hasSize(7))
                .body("errores", hasItem(containsString("división")))
                .body("errores", hasItem(containsString("El servidor de Wolkvox")))
                .body("errores", hasItem(containsString("token")))
                .body("errores", hasItem(containsString("Teams")));
    }

    @Test
    @Order(3)
    void creaLaOperacionSinExponerElToken() {
        Response r = pagina().contentType(ContentType.JSON)
                .body(Map.of("nombre", "Ventas Norte", "division", "ASSET", "vehiculo", "VENTAS NORTE", "servidorWolkvox", puerto(), "token", TOKEN,
                        "webhookTeams", "http://localhost:" + puerto() + "/teams", "periodicidadMinutos", 15,
                        "enviarTeams", true))
                .post("/api/operaciones");
        r.then().statusCode(201)
                .body("division", equalTo("ASSET"))
                .body("tokenOculto", equalTo("****1234"))
                .body("webhookOculto", equalTo("localhost"))
                .body("activa", equalTo(false))
                .body("reglasActivas", equalTo(6))
                .body("actualizadaPor", equalTo("local (sin inicio de sesión)"));
        assertFalse(r.asString().contains(TOKEN), "el token nunca vuelve a la página");
        operacionId = r.jsonPath().getLong("id");

        String guardado = QuarkusTransaction.requiringNew().call(() -> Operacion.<Operacion>findById(operacionId).tokenCifrado);
        assertTrue(guardado.startsWith("v1:") && !guardado.contains(TOKEN), "en la base de datos queda cifrado");

        pagina().contentType(ContentType.JSON).body(Map.of("nombre", "VENTAS norte", "division", "SEP", "vehiculo", "X", "servidorWolkvox", "1", "token", "x"))
                .post("/api/operaciones").then().statusCode(400).body("mensaje", containsString("Ya existe"));
    }

    @Test
    @Order(4)
    void pruebaDeConexionUsaElTokenGuardado() {
        pagina().contentType(ContentType.JSON).body(Map.of())
                .post("/api/operaciones/" + operacionId + "/probar-conexion")
                .then().statusCode(200).body("ok", equalTo(true)).body("agentes", equalTo(3))
                .body("estados", equalTo(List.of("Break", "Ready")));
    }

    @Test
    @Order(5)
    void editaLasReglas() {
        pagina().contentType(ContentType.JSON)
                .body(Map.of("estados", List.of(Map.of("nombre", "Break", "minutos", 0, "activa", true)), "metricas", List.of()))
                .put("/api/operaciones/" + operacionId + "/reglas")
                .then().statusCode(400).body("mensaje", containsString("tiempo límite"));

        pagina().contentType(ContentType.JSON)
                .body(Map.of("estados", List.of(Map.of("nombre", "Break", "minutos", 15, "activa", true, "notas", "")),
                        "metricas", List.of(Map.of("nombre", "acw_time", "minutos", 30, "activa", true, "notas", ""))))
                .put("/api/operaciones/" + operacionId + "/reglas")
                .then().statusCode(200).body("estados", hasSize(1)).body("metricas", hasSize(1));
    }

    @Test
    @Order(6)
    void subeElPlantaConColumnasPropias() throws Exception {
        pagina().multiPart("archivo", "planta.xlsx", planta(),
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .multiPart("columnaId", "Documento")
                .multiPart("columnaNombre", "Asesor")
                .multiPart("columnaCoordinador", "Supervisor")
                .multiPart("columnaCorreo", "Mail")
                .multiPart("columnaSkills", "Skill asesor")
                .post("/api/operaciones/" + operacionId + "/planta")
                .then().statusCode(200).body("agentes", equalTo(2)).body("coordinadores", equalTo(1))
                .body("archivo", equalTo("planta.xlsx"));
    }

    @Test
    @Order(7)
    void vistaPreviaDeLaTarjeta() {
        String plantilla = given().get("/api/operaciones/" + operacionId + "/tarjeta").asString();
        pagina().contentType(ContentType.JSON).body(plantilla)
                .post("/api/operaciones/" + operacionId + "/tarjeta/vista-previa")
                .then().statusCode(200)
                .body("tarjeta.type", equalTo("AdaptiveCard"))
                .body("tarjeta.msteams.entities.mentioned.id", hasItem("laura.martinez@empresa.com"))
                .body("advertencias", hasSize(0));
    }

    @Test
    @Order(8)
    void reporteManualEtiquetaSoloACoordinadoresYGuardaElExcel() {
        recibidosTeams.clear();
        Response r = pagina().post("/api/operaciones/" + operacionId + "/reportes");
        r.then().statusCode(200)
                .body("estado", equalTo("EXITO_CON_ADVERTENCIAS"))
                .body("agentes", equalTo(3))
                .body("alertas", equalTo(3))
                .body("notificaciones", equalTo(List.of("Teams")))
                .body("advertencias[0]", containsString("1 persona(s) conectada(s) en Wolkvox no están en la base"));

        assertEquals(1, recibidosTeams.size());
        String tarjeta = recibidosTeams.get(0);
        assertTrue(tarjeta.contains("<at>Laura Coordinadora</at>"), tarjeta);
        assertTrue(tarjeta.contains("\"id\":\"laura@empresa.com\""));
        assertFalse(tarjeta.contains("<at>Ana"), "los agentes no se etiquetan");
        assertFalse(tarjeta.contains("Sofía"), "quien no está en la base no se notifica");

        long reporteId = r.jsonPath().getLong("reporteId");
        byte[] excel = given().get("/api/reportes/" + reporteId + "/excel").then().statusCode(200)
                .header("Content-Disposition", startsWith("attachment"))
                .extract().asByteArray();
        assertEquals('P', (char) excel[0], "es un .xlsx (zip)");

        given().get("/api/operaciones/" + operacionId + "/reportes").then().statusCode(200)
                .body("", hasSize(1)).body("[0].excelNombre", startsWith("alertas_ventas_norte_"))
                .body("[0].solicitadoPor", equalTo("local (sin inicio de sesión)"));
        given().get("/api/operaciones/" + operacionId + "/reglas").then()
                .body("estadosVistos", equalTo(List.of("Break", "Ready")));
    }

    @Test
    @Order(81)
    void lasSkillsSeleccionadasFiltranLasAlertasYElDiaSeAcumula() {
        // La skill escrita a mano se busca en Wolkvox (1005 la tiene) y queda como filtro
        pagina().contentType(ContentType.JSON).body(Map.of("skill", "Soporte"))
                .post("/api/operaciones/" + operacionId + "/skills/buscar").then().statusCode(200)
                .body("encontrada", equalTo(true)).body("agentesWolkvox", equalTo(1))
                .body("estado.seleccionadas", equalTo(List.of("Soporte")));
        // Una skill que no existe no se guarda a menos que se pida
        pagina().contentType(ContentType.JSON).body(Map.of("skill", "Inexistente"))
                .post("/api/operaciones/" + operacionId + "/skills/buscar").then().statusCode(200)
                .body("guardada", equalTo(false));
        pagina().contentType(ContentType.JSON).body(Map.of("skills", List.of("Ventas", "Soporte")))
                .put("/api/operaciones/" + operacionId + "/skills/seleccion").then().statusCode(200)
                .body("seleccionadas", equalTo(List.of("Soporte", "Ventas")));

        recibidosTeams.clear();
        pagina().post("/api/operaciones/" + operacionId + "/reportes").then().statusCode(200)
                .body("alertas", equalTo(2), "agentes", equalTo(3));
        String tarjeta = recibidosTeams.get(0);
        assertTrue(tarjeta.contains("Ventas") && tarjeta.contains("Soporte"), tarjeta);
        assertFalse(tarjeta.contains("Luis"), "Luis es de Retención, que no está seleccionada");
        assertTrue(tarjeta.contains("5 en el día"), tarjeta);

        given().get("/api/operaciones/" + operacionId + "/reportes/dia").then().statusCode(200)
                .body("alertas", equalTo(5)).body("cortes", equalTo(2))
                .body("porSkill.find { it.skill == 'Ventas' }.alertas", equalTo(2))
                .body("porSkill.find { it.skill == 'Soporte' }.alertas", equalTo(1));
        byte[] excel = given().get("/api/operaciones/" + operacionId + "/reportes/dia/excel").then().statusCode(200)
                .extract().asByteArray();
        assertEquals('P', (char) excel[0]);
        given().get("/api/operaciones/" + operacionId + "/reportes/dia?fecha=ayer").then().statusCode(400);
    }

    @Test
    @Order(82)
    void mapeaLasSkillsDeTodaLaPlantaEnWolkvox() {
        pagina().post("/api/operaciones/" + operacionId + "/skills/mapear").then().statusCode(200)
                .body("agentesConsultados", equalTo(2)).body("agentesConSkills", equalTo(2))
                .body("estado.skills.find { it.nombre == 'Retención' }.agentesWolkvox", equalTo(1));
    }

    @Test
    @Order(83)
    void losPerfilesSonTresYCambianLaConfiguracion() {
        given().get("/api/operaciones/" + operacionId + "/perfiles").then().statusCode(200)
                .body("perfiles", hasSize(3)).body("activo", equalTo(null));
        pagina().post("/api/operaciones/" + operacionId + "/perfiles/1/aplicar").then().statusCode(400);
        pagina().contentType(ContentType.JSON).body(Map.of("nombre", "Turno mañana"))
                .put("/api/operaciones/" + operacionId + "/perfiles/4").then().statusCode(400);

        pagina().contentType(ContentType.JSON).body(Map.of("nombre", "Turno mañana"))
                .put("/api/operaciones/" + operacionId + "/perfiles/1").then().statusCode(200)
                .body("activo", equalTo(1)).body("perfiles[0].skills", equalTo(List.of("Soporte", "Ventas")));
        given().get("/api/operaciones/" + operacionId).then().body("perfilActivo", equalTo("Turno mañana"));

        // Cambiar a mano las reglas y las skills deja el perfil inactivo
        pagina().contentType(ContentType.JSON)
                .body(Map.of("estados", List.of(Map.of("nombre", "Baño", "minutos", 5, "activa", true, "notas", "")), "metricas", List.of()))
                .put("/api/operaciones/" + operacionId + "/reglas").then().statusCode(200);
        pagina().contentType(ContentType.JSON).body(Map.of("skills", List.of()))
                .put("/api/operaciones/" + operacionId + "/skills/seleccion").then().statusCode(200);
        given().get("/api/operaciones/" + operacionId).then().body("perfilActivo", equalTo(null));

        pagina().post("/api/operaciones/" + operacionId + "/perfiles/1/aplicar").then().statusCode(200).body("activo", equalTo(1));
        given().get("/api/operaciones/" + operacionId + "/reglas").then()
                .body("estados.nombre", equalTo(List.of("Break"))).body("metricas.nombre", equalTo(List.of("acw_time")));
        given().get("/api/operaciones/" + operacionId).then()
                .body("skillsSeleccionadas", equalTo(List.of("Soporte", "Ventas")))
                .body("perfilActivo", equalTo("Turno mañana"));
    }

    @Test
    @Order(84)
    void laPlantaSiguePorArchivoYLaBaseDeDatosAvisaQueFaltaConfigurarla() {
        given().get("/api/operaciones/" + operacionId + "/planta").then().statusCode(200)
                .body("origen", equalTo("ARCHIVO")).body("agentesConSkills", equalTo(2))
                .body("baseDatos.configurada", equalTo(false))
                .body("baseDatos.faltantes", hasItem("ALERTAS_PLANTA_BD_URL"));
        pagina().contentType(ContentType.JSON).body(Map.of("origen", "BASE_DATOS"))
                .put("/api/operaciones/" + operacionId + "/planta/origen").then().statusCode(400)
                .body("mensaje", containsString("no está configurada"));
    }

    @Test
    @Order(85)
    void reporteGeneralDeLaDivisionYCorreosDeCoordinadores() {
        // Todas las alertas de las campañas ASSET, incluida la persona que no está en la base
        given().get("/api/divisiones/ASSET/reporte").then().statusCode(200)
                .body("division", equalTo("ASSET"))
                .body("campanas", equalTo(1))
                .body("porCampana[0].nombre", equalTo("Ventas Norte"))
                .body("porCoordinador.nombre", hasItem("(sin coordinador)"));
        byte[] excel = given().get("/api/divisiones/ASSET/reporte/excel").then().statusCode(200)
                .extract().asByteArray();
        assertEquals('P', (char) excel[0], "es un .xlsx (zip)");
        given().get("/api/divisiones/SEP/reporte?desde=2026-01-01&hasta=2026-03-01").then().statusCode(400)
                .body("mensaje", containsString("31 días"));

        // El correo se guarda en el Excel local, uno por nombre de coordinador
        pagina().contentType(ContentType.JSON).body(Map.of("nombre", "Laura Coordinadora", "correo", "no-es-correo"))
                .put("/api/coordinadores").then().statusCode(400);
        pagina().contentType(ContentType.JSON).body(Map.of("nombre", "Laura Coordinadora", "correo", "laura.m@empresa.com"))
                .put("/api/coordinadores").then().statusCode(200).body("correo", equalTo("laura.m@empresa.com"));
        given().get("/api/coordinadores").then().statusCode(200)
                .body("baseConfigurada", equalTo(false))
                .body("coordinadores.nombre", hasItem("Laura Coordinadora"));
        given().get("/api/coordinadores/excel").then().statusCode(200);
    }

    @Test
    @Order(90)
    void tokenRechazadoSeExplica() {
        pagina().contentType(ContentType.JSON)
                .body(Map.of("nombre", "Ventas Norte", "servidorWolkvox", puerto(), "token", "otro-token-malo",
                        "periodicidadMinutos", 15))
                .put("/api/operaciones/" + operacionId).then().statusCode(200);
        pagina().post("/api/operaciones/" + operacionId + "/reportes").then().statusCode(200)
                .body("estado", equalTo("ERROR"))
                .body("motivoError", containsString("el token fue rechazado"));
    }

    @Test
    @Order(100)
    void eliminarBorraTodo() {
        pagina().delete("/api/operaciones/" + operacionId).then().statusCode(204);
        given().get("/api/operaciones/" + operacionId).then().statusCode(404)
                .body("mensaje", not(containsString("Exception")));
    }

    private static byte[] planta() throws Exception {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet();
            String[][] filas = {
                    {"Documento", "Asesor", "Supervisor", "Mail", "Skill asesor"},
                    {"1001", "Ana Gómez", "Laura Coordinadora", "laura@empresa.com", "Ventas"},
                    {"1002", "Luis Pérez", "Laura Coordinadora", "laura@empresa.com", "Retención"}};
            for (int i = 0; i < filas.length; i++) {
                Row fila = hoja.createRow(i);
                for (int c = 0; c < filas[i].length; c++) {
                    fila.createCell(c).setCellValue(filas[i][c]);
                }
            }
            libro.write(salida);
            return salida.toByteArray();
        }
    }
}
