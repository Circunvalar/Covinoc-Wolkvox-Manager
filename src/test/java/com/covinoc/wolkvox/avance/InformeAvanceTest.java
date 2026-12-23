package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.dominio.Asignacion;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Avance preview con datos inventados. */
class InformeAvanceTest {

    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 23, 10, 0);
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path carpeta;

    private Path exporte(String nombre, String... registros) throws Exception {
        Path p = carpeta.resolve(nombre + ".json");
        Files.writeString(p, "{\"code\":\"200\",\"error\":null,\"msg\":\"" + registros.length + " records were found\",\"data\":["
                + String.join(",", registros) + "]}");
        return p;
    }

    private static String reg(String agente, String codigo, String resultado) {
        return "{\"customer_name\":\"Cliente\",\"agent_id\":" + (agente == null ? "\"\"" : "\"" + agente + "\"")
                + ",\"cod_act\":\"" + codigo + "\",\"result\":\"" + resultado + "\"}";
    }

    private static PlantaActiva planta() {
        return new PlantaActiva(List.of(
                new Asignacion("5001", "ANA PEREZ", new Contacto("Laura Coordinadora", "laura@empresa.com")),
                new Asignacion("5002", "LUIS GOMEZ", new Contacto("Laura Coordinadora", "laura@empresa.com")),
                new Asignacion("5003", "MARIA RUIZ", new Contacto("Bruno Coordinador", "bruno@empresa.com"))), List.of());
    }

    @Test
    void baseAsignadaSeDetectaPorRegistrosCleanConAgente() throws Exception {
        Path json = exporte("asignada",
                reg("5001", "116", "116"), reg("5001", "", "CLEAN"), reg("5001", "", "CLEAN"), reg("5001", "", "CLEAN"),
                reg("5002", "6", "No_contesta"), reg("5002", "9", "9"), reg("5003", "", "CLEAN"), reg("5003", "", "CLEAN"));
        ConteoCampana c = ConteoAvance.contar("1021", "Mora Norte", ModoAvance.DETECTAR, json);
        assertTrue(c.asignada());
        assertTrue(c.detectado());
        assertEquals(8, c.cargados());
        assertEquals(3, c.gestionados());
        assertEquals(5, c.pendientes());

        InformeAvance i = InformeAvance.construir("Cobranza", AHORA, List.of(c), planta());
        assertEquals(3, i.asignadas().size());
        // Por coordinador (Bruno antes que Laura) y del % más bajo al más alto
        InformeAvance.FilaAgente primero = i.asignadas().get(0);
        assertEquals("5003", primero.ext());
        assertEquals("MARIA RUIZ", primero.nombre());
        assertEquals("Bruno Coordinador", primero.coordinador());
        assertEquals(2, primero.cargados());
        assertEquals(2, primero.pendientes());
        assertEquals(0, primero.gestionados());
        assertEquals("5001", i.asignadas().get(1).ext());
        assertEquals(0.25, i.asignadas().get(1).porcentaje(), 1e-9);
        assertEquals("5002", i.asignadas().get(2).ext());
        assertEquals(1.0, i.asignadas().get(2).porcentaje(), 1e-9);
        assertFalse(i.hayFree());
    }

    @Test
    void baseFreeSoloCuentaGestionadosYSuParte() throws Exception {
        Path json = exporte("free",
                reg(null, "", "CLEAN"), reg(null, "", "CLEAN"), reg("5001", "116", "116"), reg("5001", "6", "6"),
                reg("5002", "9", "9"), reg("7777", "2", "2"));
        ConteoCampana c = ConteoAvance.contar("1030", "Free Sur", ModoAvance.DETECTAR, json);
        assertFalse(c.asignada(), "los CLEAN no traen agente: es free");
        InformeAvance i = InformeAvance.construir("Cobranza", AHORA, List.of(c), planta());
        assertEquals(3, i.free().size());
        InformeAvance.FilaFree desconocido = i.free().stream().filter(f -> f.ext().equals("7777")).findFirst().orElseThrow();
        assertEquals(InformeAvance.SIN_PLANTA, desconocido.coordinador());
        InformeAvance.FilaFree ana = i.free().stream().filter(f -> f.ext().equals("5001")).findFirst().orElseThrow();
        assertEquals(2, ana.gestionados());
        assertEquals(0.5, ana.participacion(), 1e-9);
        assertEquals(InformeAvance.SIN_PLANTA, i.coordinadores().get(i.coordinadores().size() - 1).coordinador(),
                "Sin planta va al final");
    }

    @Test
    void elModoElegidoGanaALaDeteccion() throws Exception {
        Path json = exporte("forzada", reg(null, "", "CLEAN"), reg("5001", "116", "116"));
        assertTrue(ConteoAvance.contar("1", "X", ModoAvance.ASIGNADA, json).asignada());
        assertFalse(ConteoAvance.contar("1", "X", ModoAvance.ASIGNADA, json).detectado());
        assertFalse(ConteoAvance.contar("1", "X", ModoAvance.FREE, exporte("f2", reg("5001", "", "CLEAN"))).asignada());
    }

    @Test
    void respuestaSinRegistrosEsError() throws Exception {
        Path p = carpeta.resolve("mal.json");
        Files.writeString(p, "{\"code\":\"401\",\"error\":\"token\"}");
        assertThrows(com.covinoc.wolkvox.error.FuenteDatosException.class,
                () -> ConteoAvance.contar("1", "X", ModoAvance.DETECTAR, p));
    }

    private InformeAvance mixto(int agentes) throws Exception {
        List<String> asignada = new ArrayList<>();
        List<String> libre = new ArrayList<>();
        for (int a = 0; a < agentes; a++) {
            String id = String.valueOf(6000 + a);
            for (int r = 0; r < 10; r++) {
                asignada.add(reg(id, r < a % 10 ? "116" : "", r < a % 10 ? "116" : "CLEAN"));
            }
            libre.add(reg(id, "6", "6"));
        }
        libre.add(reg(null, "", "CLEAN"));
        ConteoCampana c1 = ConteoAvance.contar("1021", "Mora Norte", ModoAvance.DETECTAR, exporte("m1", asignada.toArray(String[]::new)));
        ConteoCampana c2 = ConteoAvance.contar("1030", "Free Sur", ModoAvance.DETECTAR, exporte("m2", libre.toArray(String[]::new)));
        return InformeAvance.construir("Cobranza", AHORA, List.of(c1, c2), planta());
    }

    @Test
    void excelConTablasFiltrosYEscalaDeColor() throws Exception {
        InformeAvance i = mixto(12);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelAvance.escribir(i, out);
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertEquals(List.of("Asignadas", "Free", "Por coordinador", "Campañas"),
                    List.of(libro.getSheetName(0), libro.getSheetName(1), libro.getSheetName(2), libro.getSheetName(3)));
            XSSFSheet hoja = libro.getSheet("Asignadas");
            DataFormatter f = new DataFormatter();
            assertEquals("EXT", f.formatCellValue(hoja.getRow(3).getCell(0)));
            assertEquals("%", f.formatCellValue(hoja.getRow(3).getCell(6)));
            assertEquals(1, hoja.getTables().size(), "formato de tabla con filtros");
            assertTrue(hoja.getTables().get(0).getCTTable().isSetAutoFilter());
            assertEquals(1, hoja.getSheetConditionalFormatting().getNumConditionalFormattings(), "escala de color en el %");
            assertEquals("0%", f.formatCellValue(hoja.getRow(4).getCell(6)), "el % más bajo primero");
            Sheet campanas = libro.getSheet("Campañas");
            assertEquals("TOTAL", f.formatCellValue(campanas.getRow(6).getCell(0)));
            Files.write(carpeta.resolve("avance.xlsx"), out.toByteArray());
        }
    }

    @Test
    void tarjetaConTablaYSePartePorTamano() throws Exception {
        List<byte[]> pocos = TarjetaAvance.mensajes(mixto(6));
        assertEquals(1, pocos.size());
        JsonNode tarjeta = JSON.readTree(pocos.get(0)).get("attachments").get(0).get("content");
        assertEquals("1.5", tarjeta.get("version").asText());
        String texto = tarjeta.toString();
        assertTrue(texto.contains("\"type\":\"Table\""));
        assertTrue(texto.contains("Bases asignadas") && texto.contains("Bases free") && texto.contains("Por coordinador"));
        assertTrue(texto.contains("\"style\":\"attention\"") && texto.contains("\"style\":\"good\""));

        List<byte[]> muchos = TarjetaAvance.mensajes(mixto(150));
        assertTrue(muchos.size() > 1, "150 agentes no caben en una sola tarjeta");
        for (int n = 0; n < muchos.size(); n++) {
            assertTrue(muchos.get(n).length <= 28_000, "cada mensaje cabe en Teams");
            assertTrue(new String(muchos.get(n), java.nio.charset.StandardCharsets.UTF_8)
                    .contains("parte " + (n + 1) + " de " + muchos.size()));
        }
        int filas = 0;
        for (byte[] m : muchos) {
            for (JsonNode b : JSON.readTree(m).get("attachments").get(0).get("content").get("body")) {
                if ("Table".equals(b.path("type").asText()) && b.get("rows").get(0).toString().contains("NOMBRE")
                        && b.get("rows").get(0).toString().contains("CARGADOS")) {
                    filas += b.get("rows").size() - 1;
                }
            }
        }
        assertEquals(150, filas, "no se pierde ningún agente al partir");
    }

    @Test
    void colorRelativoComoLaEscalaDeExcel() {
        double[] r = {0.0, 0.4};
        assertEquals("attention", TarjetaAvance.color(0.0, r));
        assertEquals("warning", TarjetaAvance.color(0.2, r));
        assertEquals("good", TarjetaAvance.color(0.4, r));
        assertEquals("attention", TarjetaAvance.color(0, new double[]{0, 0}));
        assertEquals("21%", TarjetaAvance.pct(0.2127));
    }
}
