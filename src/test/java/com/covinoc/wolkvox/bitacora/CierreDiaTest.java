package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.campanas.TipoCampana;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.exportes.NombreExporte;
import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import com.covinoc.wolkvox.seguridad.FiltroPeticionesApi;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cierre del día: una consulta campaign_15 por campaña da el gestionado y el exporte. Datos inventados. */
@QuarkusTest
class CierreDiaTest {

    private static HttpServer simulado;
    private static final Map<String, Integer> llamadas = new ConcurrentHashMap<>();

    @Inject
    CierreDia cierre;

    @Inject
    Clock reloj;

    private Path exportes;
    private long operacionId;
    private long c17;
    private long c19;
    private long cError;
    private LocalDate hoy;

    @BeforeAll
    static void iniciar() throws IOException {
        simulado = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        simulado.createContext("/api/v2/campaign.php", CierreDiaTest::responder);
        simulado.start();
    }

    @AfterAll
    static void detener() {
        simulado.stop(0);
    }

    private static void responder(HttpExchange ex) throws IOException {
        String q = ex.getRequestURI().getRawQuery();
        String id = q.replaceAll(".*campaign_id=(\\d+).*", "$1");
        llamadas.merge(id, 1, Integer::sum);
        int status = 200;
        String cuerpo = """
                {"code":200,"error":null,"msg":"3 records were found","data":[
                  {"nombre_cliente":"CLIENTE A","tel1":"3000000001","cod_act":"500","result":"ANSWER"},
                  {"nombre_cliente":"CLIENTE B","tel1":"3000000002","cod_act":"","result":"NO-ANSWER"},
                  {"nombre_cliente":"CLIENTE C","tel1":"3000000003","cod_act":null,"result":"CLEAN"}]}""";
        if (id.equals("7203")) {
            status = 500;
            cuerpo = "error interno";
        }
        byte[] b = cuerpo.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, b.length);
        ex.getResponseBody().write(b);
        ex.close();
    }

    @BeforeEach
    void preparar() throws Exception {
        llamadas.clear();
        hoy = LocalDate.now(reloj);
        exportes = Files.createTempDirectory("exportes-cierre");
        operacionId = given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON)
                .body(Map.of("nombre", "Cierre Prueba " + System.nanoTime(), "division", "ACTIVITY", "vehiculo", "X",
                        "servidorWolkvox", String.valueOf(simulado.getAddress().getPort()), "token", "token-prueba-cierre"))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        QuarkusTransaction.requiringNew().run(() -> {
            // Que no se crucen campañas activas de otras pruebas
            Campana.update("activaDia = null where activaDia is not null");
            AjustesBitacora.actuales().carpetaExportes = exportes.toString();
        });
        c17 = campana("7201", "17:00");
        c19 = campana("7202", "19:00");
        cError = campana("7203", "17:00");
    }

    @AfterEach
    void limpiar() {
        QuarkusTransaction.requiringNew().run(() -> AjustesBitacora.actuales().carpetaExportes = null);
    }

    private long campana(String id, String horaFinal) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = new Campana();
            c.operacionId = operacionId;
            c.campaignId = id;
            c.nombre = "CAMPANA " + id;
            c.tipoWolkvox = "predictive";
            c.agregadaPor = "prueba";
            c.agregadaEn = LocalDateTime.now();
            c.consultadaEn = LocalDateTime.now();
            c.activaDia = hoy;
            c.persist();
            FilaBitacora f = new FilaBitacora();
            f.fecha = hoy;
            f.operacionId = operacionId;
            f.campanaId = c.id;
            f.campaignId = id;
            f.nombreCampana = c.nombre;
            f.nombreLista = "LISTA_" + id;
            f.horaInicio = "08:00";
            f.horaFinal = horaFinal;
            f.estrategiaMarcacion = "PREDICTIVA";
            f.estadoCargue = FilaBitacora.Estado.CARGADA;
            f.registrosCargados = 3;
            f.creadaEn = LocalDateTime.now();
            f.persist();
            return c.id;
        });
    }

    private FilaBitacora fila(long campana) {
        return QuarkusTransaction.requiringNew().call(() -> FilaBitacora.buscar(hoy, campana).orElseThrow());
    }

    @Test
    void cierraCadaCampanaASuHora() throws Exception {
        cierre.revisarEn(hoy.atTime(16, 59));
        assertTrue(llamadas.isEmpty(), "antes de las 5 no hace nada");

        cierre.revisarEn(hoy.atTime(17, 0));
        assertEquals(1, llamadas.get("7201"));
        assertNull(llamadas.get("7202"), "la de las 7 aún no");
        FilaBitacora f = fila(c17);
        assertEquals("OK", f.descargaInforme);
        assertEquals(2, f.totalGestionado, "ANSWER y NO-ANSWER están gestionados; CLEAN no");
        String nombre = NombreExporte.generar("7201", TipoCampana.PREDICTIVE, "CAMPANA 7201", hoy);
        assertTrue(Files.exists(exportes.resolve(nombre)), nombre);
        FilaBitacora e = fila(cError);
        assertEquals("ERROR", e.descargaInforme);
        assertNull(e.totalGestionado);

        cierre.revisarEn(hoy.atTime(17, 30));
        assertEquals(1, llamadas.get("7201"));
        assertEquals(1, llamadas.get("7203"), "el error no se reintenta solo");

        cierre.revisarEn(hoy.atTime(19, 0));
        assertEquals(1, llamadas.get("7202"));
        assertEquals("OK", fila(c19).descargaInforme);
        assertEquals(1, llamadas.get("7201"), "una sola consulta por campaña");
    }

    @Test
    void manualSeleccionadas() {
        List<CierreDia.Resultado> r = cierre.cerrar(List.of(c19, cError), "analista");
        assertEquals(2, r.size());
        assertEquals(2, r.get(0).gestionados());
        assertTrue(r.get(1).error() != null);
        assertEquals(1, llamadas.get("7202"));
    }

    @Test
    void sinCarpetaDeExportesAvisaAntes() {
        QuarkusTransaction.requiringNew().run(() -> AjustesBitacora.actuales().carpetaExportes = null);
        ValidacionException e = assertThrows(ValidacionException.class, () -> cierre.cerrar(List.of(c17), "analista"));
        assertTrue(e.getMessage().contains("carpeta de exportes"), e.getMessage());
        assertTrue(llamadas.isEmpty());
    }
}
