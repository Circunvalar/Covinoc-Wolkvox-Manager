package com.covinoc.wolkvox.bitacora;

import com.covinoc.wolkvox.persistencia.AjustesBitacora;
import com.covinoc.wolkvox.persistencia.FilaBitacora;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Escritura en la carpeta de salida, archivo abierto y emparejado. Datos inventados. */
@QuarkusTest
class EscritorBitacoraTest {

    @Inject
    EscritorBitacora escritor;

    private Path salida;

    @BeforeEach
    void preparar() throws Exception {
        salida = Files.createTempDirectory("bitacora-salida");
        Path manual = salida.resolve("manual.xlsx");
        ExcelBitacora.escribir(List.of(new FilaExcel(List.of("01/12/2026", "8:AM", "5:PM", "6001", "LISTA_VIEJA", "OTRA", "NUEVA",
                "", "100", "", "", "", "OK", "94", "", ""))), manual);
        QuarkusTransaction.requiringNew().run(() -> {
            FilaBitacora.deleteAll();
            AjustesBitacora a = AjustesBitacora.actuales();
            a.carpetaSalida = salida.toString();
            a.rutaManual = manual.toString();
            a.pendienteEscribir = false;
            a.ultimoError = null;
            FilaBitacora f = new FilaBitacora();
            f.fecha = LocalDate.of(2026, 12, 29);
            f.operacionId = 1L;
            f.campanaId = 1L;
            f.campaignId = "7001";
            f.nombreLista = "LISTA_APP";
            f.horaInicio = "10:00";
            f.horaFinal = "17:00";
            f.estrategiaMarcacion = "PREDICTIVA";
            f.estadoCargue = FilaBitacora.Estado.CARGADA;
            f.registrosCargados = 300;
            f.creadaEn = LocalDateTime.now();
            f.persist();
        });
    }

    @AfterEach
    void restaurar() {
        escritor.usarReemplazo(null);
        QuarkusTransaction.requiringNew().run(() -> {
            FilaBitacora.deleteAll();
            AjustesBitacora a = AjustesBitacora.actuales();
            a.carpetaSalida = null;
            a.rutaManual = null;
            a.pendienteEscribir = false;
        });
    }

    @Test
    void archivoAbiertoQuedaPendienteYLuegoSeEscribe() throws Exception {
        escritor.usarReemplazo((o, d) -> {
            throw new AccessDeniedException(d.toString());
        });
        assertFalse(escritor.escribirApp());
        assertTrue(QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().pendienteEscribir));
        assertFalse(Files.exists(salida.resolve(EscritorBitacora.ARCHIVO_APP)));

        escritor.usarReemplazo(null);
        escritor.reintentar();
        assertTrue(Files.exists(salida.resolve(EscritorBitacora.ARCHIVO_APP)));
        assertFalse(QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().pendienteEscribir));
        assertEquals("LISTA_APP", BitacoraManual.leer(salida.resolve(EscritorBitacora.ARCHIVO_APP)).get(0).valores().get(4));
    }

    @Test
    void emparejaManualYApp() throws Exception {
        assertNull(escritor.emparejar());
        List<FilaExcel> c = BitacoraManual.leer(salida.resolve(EscritorBitacora.ARCHIVO_CONSOLIDADO));
        assertEquals(List.of("LISTA_VIEJA", "LISTA_APP"), c.stream().map(f -> f.valores().get(4)).toList());
        assertTrue(QuarkusTransaction.requiringNew().call(() -> AjustesBitacora.actuales().ultimoEmparejado) != null);
    }
}
