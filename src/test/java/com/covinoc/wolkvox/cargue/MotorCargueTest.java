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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Cargue en bloques con pausa, reintentos y bitácora. Wolkvox falso y datos inventados. */
@QuarkusTest
class MotorCargueTest {

    @Inject
    MotorCargue motor;

    @Inject
    ServicioCargue servicio;

    @Inject
    Clock reloj;

    private final List<Duration> pausas = new CopyOnWriteArrayList<>();
    private final List<Integer> enviados = new CopyOnWriteArrayList<>();
    private final Deque<ResultadoEnvio> guion = new ArrayDeque<>();
    private Path carpeta;
    private long operacionId;
    private long campanaPds;
    private long campanaPreview;

    @BeforeEach
    void preparar() throws Exception {
        carpeta = Files.createTempDirectory("bases-prueba");
        operacionId = given().header(FiltroPeticionesApi.CABECERA, FiltroPeticionesApi.VALOR).contentType(ContentType.JSON)
                .body(Map.of("nombre", "Cargue Prueba " + System.nanoTime(), "division", "ACTIVITY", "vehiculo", "X",
                        "servidorWolkvox", "18999", "token", "token-prueba-cargue"))
                .post("/api/operaciones").then().statusCode(201).extract().<Integer>path("id").longValue();
        campanaPds = campana("7001", "CAMPANA PDS", "predictive");
        campanaPreview = campana("7002", "CAMPANA PREVIEW", "preview");
        servicio.guardarCarpeta(operacionId, carpeta.toString());
        motor.usarPausa(pausas::add);
        motor.usarEnviador((servidor, token, formato, campaignId, registros) -> {
            enviados.add(registros.size());
            synchronized (guion) {
                return guion.isEmpty() ? new ResultadoEnvio.Confirmado(registros.size()) : guion.poll();
            }
        });
    }

    @AfterEach
    void restaurar() {
        motor.usarPausa(null);
        motor.usarEnviador(null);
    }

    private long campana(String id, String nombre, String tipo) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = new Campana();
            c.operacionId = operacionId;
            c.campaignId = id;
            c.nombre = nombre;
            c.tipoWolkvox = tipo;
            c.agregadaPor = "prueba";
            c.agregadaEn = LocalDateTime.now();
            c.consultadaEn = LocalDateTime.now();
            c.persist();
            return c.id;
        });
    }

    private void base(String nombre, FormatoBase f, int filas, String tel) throws Exception {
        StringBuilder sb = new StringBuilder(String.join(";", f.columnas())).append('\n');
        for (int i = 0; i < filas; i++) {
            List<String> v = new ArrayList<>();
            for (String c : f.columnas()) {
                v.add(c.equals("customer_name") ? "CLIENTE " + i : c.equals("tel1") ? tel : "");
            }
            sb.append(String.join(";", v)).append('\n');
        }
        Files.writeString(carpeta.resolve(nombre), sb.toString());
    }

    private FilaBitacora fila(long campana) {
        return QuarkusTransaction.requiringNew().call(() -> FilaBitacora.buscar(LocalDate.now(reloj), campana).orElseThrow());
    }

    private void cargar(String archivo, long campana) {
        servicio.cargar(operacionId, List.of(new SolicitudCargue(archivo, campana, "10:00", "17:00")));
        motor.esperar(operacionId);
    }

    @Test
    void listaLasBasesConSuValidacion() throws Exception {
        base("BUENA.csv", FormatoBase.PREDICTIVA, 3, "9573001112233");
        base("MALA.csv", FormatoBase.PREVIEW, 2, "3001112233");
        Files.writeString(carpeta.resolve("notas.txt"), "no es base");
        List<VistaBase> bases = servicio.bases(operacionId);
        assertEquals(List.of("BUENA.csv", "MALA.csv"), bases.stream().map(VistaBase::archivo).toList());
        assertTrue(bases.get(0).cargable());
        assertEquals("PREDICTIVA", bases.get(0).formato());
        assertEquals("957", bases.get(0).troncal());
        assertEquals("PREVIEW", bases.get(1).formato());
        assertTrue(bases.get(1).motivos().stream().anyMatch(m -> m.contains("sin prefijo")), bases.get(1).motivos().toString());
    }

    @Test
    void cargaEnBloquesConPausa() throws Exception {
        base("GRANDE.csv", FormatoBase.PREDICTIVA, 25_000, "9573001112233");
        cargar("GRANDE.csv", campanaPds);
        assertEquals(List.of(10_000, 10_000, 5_000), enviados);
        assertEquals(List.of(Duration.ofSeconds(30), Duration.ofSeconds(30)), pausas);
        FilaBitacora f = fila(campanaPds);
        assertEquals(FilaBitacora.Estado.CARGADA, f.estadoCargue);
        assertEquals(25_000, f.registrosCargados);
        assertEquals(3, f.bloquesConfirmados);
        assertEquals("GRANDE", f.nombreLista);
        assertEquals("957", f.troncal);
        assertEquals("PREDICTIVA", f.estrategiaMarcacion);
        assertTrue(QuarkusTransaction.requiringNew().call(() -> ((Campana) Campana.findById(campanaPds)).activaEn(LocalDate.now(reloj))));
    }

    @Test
    void reintentaCuandoWolkvoxRechaza() throws Exception {
        base("B.csv", FormatoBase.PREDICTIVA, 5, "9573001112233");
        guion.add(new ResultadoEnvio.Rechazado("HTTP 429"));
        guion.add(new ResultadoEnvio.Rechazado("HTTP 429"));
        cargar("B.csv", campanaPds);
        assertEquals(3, enviados.size());
        assertEquals(List.of(Duration.ofSeconds(60), Duration.ofSeconds(60)), pausas);
        assertEquals(FilaBitacora.Estado.CARGADA, fila(campanaPds).estadoCargue);
    }

    @Test
    void trasTresReintentosQuedaEnError() throws Exception {
        base("B.csv", FormatoBase.PREDICTIVA, 5, "9573001112233");
        for (int i = 0; i < 4; i++) {
            guion.add(new ResultadoEnvio.Rechazado("HTTP 500"));
        }
        cargar("B.csv", campanaPds);
        assertEquals(4, enviados.size(), "1 intento + 3 reintentos");
        FilaBitacora f = fila(campanaPds);
        assertEquals(FilaBitacora.Estado.ERROR, f.estadoCargue);
        assertTrue(f.mensaje.contains("HTTP 500"), f.mensaje);
    }

    @Test
    void datosRechazadosNoSeReintentanYQuedanEnError() throws Exception {
        base("D.csv", FormatoBase.PREDICTIVA, 5, "9573001112233");
        guion.add(new ResultadoEnvio.DatosRechazados(0, 5, "Invalid phone (5)"));
        cargar("D.csv", campanaPds);
        assertEquals(1, enviados.size(), "un error de datos no se arregla reintentando");
        assertTrue(pausas.isEmpty(), pausas.toString());
        FilaBitacora f = fila(campanaPds);
        assertEquals(FilaBitacora.Estado.ERROR, f.estadoCargue);
        assertTrue(f.mensaje.contains("Invalid phone (5)"), f.mensaje);
        assertTrue(f.mensaje.contains("0 de 5"), f.mensaje);
    }

    @Test
    void datosRechazadosParcialSumaLosQueEntraron() throws Exception {
        base("E.csv", FormatoBase.PREDICTIVA, 5, "9573001112233");
        guion.add(new ResultadoEnvio.DatosRechazados(3, 2, "Invalid gender (2)"));
        cargar("E.csv", campanaPds);
        FilaBitacora f = fila(campanaPds);
        assertEquals(FilaBitacora.Estado.ERROR, f.estadoCargue);
        assertEquals(3, f.registrosCargados);
        assertTrue(f.mensaje.contains("3 de 5"), f.mensaje);
    }

    @Test
    void resultadoInciertoNoSeReintenta() throws Exception {
        base("G.csv", FormatoBase.PREDICTIVA, 15_000, "9573001112233");
        guion.add(new ResultadoEnvio.Confirmado(10_000));
        guion.add(new ResultadoEnvio.Incierto("timeout"));
        cargar("G.csv", campanaPds);
        assertEquals(2, enviados.size(), "no reenvía el bloque incierto");
        FilaBitacora f = fila(campanaPds);
        assertEquals(FilaBitacora.Estado.REVISAR, f.estadoCargue);
        assertEquals(1, f.bloquesConfirmados);
        assertEquals(10_000, f.registrosCargados);
    }

    @Test
    void baseNoCargableNoSeEnvia() throws Exception {
        base("M.csv", FormatoBase.PREDICTIVA, 2, "3001112233");
        assertThrows(ValidacionException.class,
                () -> servicio.cargar(operacionId, List.of(new SolicitudCargue("M.csv", campanaPds, "10:00", "17:00"))));
        assertTrue(enviados.isEmpty());
    }

    @Test
    void formatoDistintoAlDeLaCampana() throws Exception {
        base("P.csv", FormatoBase.PREVIEW, 2, "9573001112233");
        ValidacionException e = assertThrows(ValidacionException.class,
                () -> servicio.cargar(operacionId, List.of(new SolicitudCargue("P.csv", campanaPds, "10:00", "17:00"))));
        assertTrue(e.getMessage().toLowerCase().contains("preview"), e.getMessage());
    }

    @Test
    void dosBasesALaMismaCampanaUnaFila() throws Exception {
        base("A.csv", FormatoBase.PREVIEW, 3, "9573001112233");
        base("B.csv", FormatoBase.PREVIEW, 2, "9573001112233");
        cargar("A.csv", campanaPreview);
        cargar("B.csv", campanaPreview);
        FilaBitacora f = fila(campanaPreview);
        assertEquals("A + B", f.nombreLista);
        assertEquals(5, f.registrosCargados);
        assertEquals("PREVIEW", f.estrategiaMarcacion);
        assertEquals(1, QuarkusTransaction.requiringNew().call(() -> FilaBitacora.delDia(LocalDate.now(reloj), operacionId).size()));
    }

    @Test
    void segundaBaseTrasUnErrorQuedaEnRevisar() throws Exception {
        base("A.csv", FormatoBase.PREDICTIVA, 3, "9573001112233");
        base("B.csv", FormatoBase.PREDICTIVA, 2, "9573001112233");
        for (int i = 0; i < 4; i++) {
            guion.add(new ResultadoEnvio.Rechazado("HTTP 500"));
        }
        cargar("A.csv", campanaPds);
        assertEquals(FilaBitacora.Estado.ERROR, fila(campanaPds).estadoCargue);
        cargar("B.csv", campanaPds);
        FilaBitacora f = fila(campanaPds);
        assertEquals(FilaBitacora.Estado.REVISAR, f.estadoCargue, "no puede quedar en CARGANDO ni pasar por CARGADA");
        assertEquals(2, f.registrosCargados);
        assertTrue(f.mensaje.contains("1 de 2"), f.mensaje);
    }

    @Test
    void blasterPorElNombreDeLaLista() throws Exception {
        base("ESP_COBRO_blaster_20261229.csv", FormatoBase.PREDICTIVA, 1, "9573001112233");
        cargar("ESP_COBRO_blaster_20261229.csv", campanaPds);
        assertEquals("BLASTER", fila(campanaPds).estrategiaMarcacion);
    }

    @Test
    void siLaAppSeCerroDuranteElCargueQuedaEnRevisar() {
        long id = QuarkusTransaction.requiringNew().call(() -> {
            FilaBitacora f = new FilaBitacora();
            f.fecha = LocalDate.now(reloj);
            f.operacionId = operacionId;
            f.campanaId = campanaPds;
            f.campaignId = "7001";
            f.nombreLista = "INTERRUMPIDA";
            f.horaInicio = "10:00";
            f.horaFinal = "17:00";
            f.estrategiaMarcacion = "PREDICTIVA";
            f.estadoCargue = FilaBitacora.Estado.CARGANDO;
            f.bloquesTotal = 3;
            f.bloquesConfirmados = 1;
            f.creadaEn = LocalDateTime.now(reloj);
            f.persist();
            return f.id;
        });
        motor.alIniciar();
        FilaBitacora f = QuarkusTransaction.requiringNew().call(() -> FilaBitacora.findById(id));
        assertEquals(FilaBitacora.Estado.REVISAR, f.estadoCargue);
        assertTrue(f.mensaje.contains("se cerró"), f.mensaje);
    }

    @Test
    void horarioInvalido() throws Exception {
        base("H.csv", FormatoBase.PREDICTIVA, 1, "9573001112233");
        assertThrows(ValidacionException.class,
                () -> servicio.cargar(operacionId, List.of(new SolicitudCargue("H.csv", campanaPds, "17:00", "10:00"))));
        assertThrows(ValidacionException.class,
                () -> servicio.cargar(operacionId, List.of(new SolicitudCargue("../H.csv", campanaPds, "10:00", "17:00"))));
    }
}
