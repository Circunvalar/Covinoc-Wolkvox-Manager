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
            assertEquals("COORDINADOR", f.formatCellValue(hoja.getRow(3).getCell(1)), "arriba el resumen por coordinador");
            assertEquals("1021 Mora Norte", f.formatCellValue(hoja.getRow(3).getCell(2)), "una columna por campaña asignada");
            assertEquals(1, hoja.getTables().size(), "formato de tabla con filtros");
            assertTrue(hoja.getTables().get(0).getCTTable().isSetAutoFilter());
            int inicio = hoja.getTables().get(0).getStartRowIndex();
            assertEquals("% DE GESTIÓN", f.formatCellValue(hoja.getRow(inicio).getCell(6)));
            assertEquals(12, hoja.getTables().get(0).getEndRowIndex() - inicio, "una fila por agente en la campaña");
            assertEquals(2, hoja.getSheetConditionalFormatting().getNumConditionalFormattings(), "escala en el resumen y barra en el %");
            XSSFSheet free = libro.getSheet("Free");
            int iFree = free.getTables().get(0).getStartRowIndex();
            assertEquals(List.of("ID", "AGENTE", "COORD", "CAMPAÑA", "GESTIONADOS", "% DEL TOTAL"),
                    java.util.stream.IntStream.range(0, 6).mapToObj(c -> f.formatCellValue(free.getRow(iFree).getCell(c))).toList(),
                    "sin columna de tipo: va por hojas");
            Sheet campanas = libro.getSheet("Campañas");
            assertEquals("TOTAL", f.formatCellValue(campanas.getRow(6).getCell(0)));
            Files.write(carpeta.resolve("avance.xlsx"), out.toByteArray());
        }
    }

    private static JsonNode tarjeta(byte[] mensaje) throws Exception {
        return JSON.readTree(mensaje).get("attachments").get(0).get("content");
    }

    /** Filas de datos (sin encabezado) de la tabla cuyo encabezado contiene ese texto. */
    private static List<List<String>> filas(JsonNode tarjeta, String encabezado) {
        List<List<String>> r = new ArrayList<>();
        tarjeta.findParents("rows").forEach(t -> {
            if ("Table".equals(t.path("type").asText()) && t.get("rows").get(0).toString().contains(encabezado)) {
                for (int i = 1; i < t.get("rows").size(); i++) {
                    List<String> celdas = new ArrayList<>();
                    t.get("rows").get(i).get("cells").forEach(c -> celdas.add(c.get("items").get(0).get("text").asText()));
                    r.add(celdas);
                }
            }
        });
        return r;
    }

    @Test
    void mensajeDeFabricaConTablasColoresYEtiquetas() throws Exception {
        MensajeAvance.Resultado r = MensajeAvance.armar(EjemploAvance.informe("Cobranza", AHORA, true), PlantillaAvance.porDefecto());
        assertEquals(1, r.mensajes().size());
        JsonNode t = tarjeta(r.mensajes().get(0));
        assertEquals("1.5", t.get("version").asText());
        String texto = t.toString();
        assertTrue(texto.contains("Por coordinador") && !texto.contains("Bases asignadas") && !texto.contains("Bases free"),
                "de fábrica sin asesores: van en el Excel");
        assertTrue(texto.contains("\"style\":\"attention\"") && texto.contains("\"style\":\"good\""));
        assertTrue(texto.contains("Cobranza · 2026-12-23 10:00"));
        assertTrue(texto.contains("Coordinadores: <at>Jorge Ramírez</at>, <at>Laura Martínez</at>, Sin planta"));
        JsonNode entidades = t.get("msteams").get("entities");
        assertEquals(2, entidades.size(), "los dos coordinadores con correo quedan etiquetados");
        assertEquals("laura.martinez@empresa.com", entidades.get(1).get("mentioned").get("id").asText());
        JsonNode conAsesores = tarjeta(MensajeAvance.armar(EjemploAvance.informe("Cobranza", AHORA, true), conTodosLosBloques()).mensajes().get(0));
        assertEquals(List.of("1002", "Luis Pérez", "Laura Martínez", "45", "40", "5", "11%"),
                filas(conAsesores, "CARGADOS").stream().filter(f -> f.get(0).equals("1002")).findFirst().orElseThrow());
        assertEquals("Total", filas(t, "CAMPAÑA").get(2).get(1));
        assertTrue(r.advertencias().isEmpty(), r.advertencias().toString());
    }

    @Test
    void unMensajePorCoordinadorSoloConLosElegidos() throws Exception {
        PlantillaAvance d = PlantillaAvance.porDefecto();
        PlantillaAvance p = new PlantillaAvance(d.modo(), d.titulo(), d.colorTitulo(), d.subtitulo(), d.mensaje(),
                PlantillaAvance.Envio.POR_COORDINADOR, List.of("laura martinez", "Jorge Ramírez"), d.lineaCoordinadores(),
                d.encabezadoCoordinador(), d.bloques(), d.orden(), d.soloPorDebajoDe(), d.colores(), 10, 30, "", null);
        MensajeAvance.Resultado r = MensajeAvance.armar(EjemploAvance.informe("Cobranza", AHORA, true), p);
        assertEquals(2, r.mensajes().size(), "uno por cada coordinador elegido (Sin planta no)");
        JsonNode jorge = tarjeta(r.mensajes().get(0));
        assertTrue(jorge.toString().contains("Coordinador: <at>Jorge Ramírez</at>"));
        assertEquals(1, jorge.get("msteams").get("entities").size());
        assertTrue(filas(jorge, "NOMBRE").stream().allMatch(f -> f.get(2).equals("Jorge Ramírez")));
        assertFalse(jorge.toString().contains("Laura Martínez"));
        JsonNode laura = tarjeta(r.mensajes().get(1));
        assertEquals("laura.martinez@empresa.com", laura.get("msteams").get("entities").get(0).get("mentioned").get("id").asText());
    }

    @Test
    void columnasFiltroOrdenYColoresFijos() throws Exception {
        PlantillaAvance d = PlantillaAvance.porDefecto();
        List<PlantillaAvance.Bloque> bloques = new ArrayList<>();
        for (PlantillaAvance.Bloque b : d.bloques()) {
            if (b.tipo() == PlantillaAvance.TipoBloque.ASESORES) {
                List<PlantillaAvance.Columna> cols = new ArrayList<>();
                cols.add(new PlantillaAvance.Columna("porcentaje", "AVANCE", true));
                cols.add(new PlantillaAvance.Columna("nombre", "ASESOR", true));
                cols.add(new PlantillaAvance.Columna("ext", "EXT", false));
                bloques.add(new PlantillaAvance.Bloque(b.tipo(), "Quiénes van atrás", true, cols));
            } else {
                bloques.add(new PlantillaAvance.Bloque(b.tipo(), b.titulo(), false, b.columnas()));
            }
        }
        PlantillaAvance p = new PlantillaAvance(d.modo(), "Avance {fecha}", d.colorTitulo(), "", "Hola equipo", PlantillaAvance.Envio.UNO,
                List.of(), "", d.encabezadoCoordinador(), bloques, PlantillaAvance.Orden.MAYOR_PORCENTAJE, 60,
                PlantillaAvance.Colores.FIJO, 20, 50, "Pie {total_porcentaje}", null);
        JsonNode t = tarjeta(MensajeAvance.armar(EjemploAvance.informe("Cobranza", AHORA, true), p).mensajes().get(0));
        String texto = t.toString();
        assertTrue(texto.contains("Avance 2026-12-23") && texto.contains("Hola equipo") && texto.contains("Pie 42%"));
        assertFalse(texto.contains("Bases free") || texto.contains("Coordinadores:"), "lo oculto no sale");
        List<List<String>> filas = filas(t, "ASESOR");
        // 1001 = 75% queda fuera del filtro (< 60%); el resto de mayor a menor
        assertEquals(4, filas.size(), "María 57%, Pedro 40%, 1006 33% y Luis 11%");
        assertEquals(List.of("57%", "María Rojas"), filas.get(0));
        assertEquals(List.of("11%", "Luis Pérez"), filas.get(3));
        assertTrue(texto.contains("\"style\":\"warning\""), "57% con rangos fijos 20/50 es verde y 40% amarillo");
        assertEquals(1, t.findParents("rows").size(), "solo una tabla");
    }

    @Test
    void jsonAvanzadoConVariablesYListas() throws Exception {
        String json = """
                {"type":"AdaptiveCard","version":"1.5","body":[
                  {"type":"TextBlock","text":"Total ${total_gestionados}/${total_cargados} (${total_porcentaje}) ${coordinadores}"},
                  {"type":"TextBlock","$data":"${lista_asesores}","$when":"${hay_asesores}","text":"${nombre}: ${porcentaje}"}]}""";
        PlantillaAvance d = PlantillaAvance.porDefecto();
        PlantillaAvance p = new PlantillaAvance(com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo.AVANZADO, d.titulo(), d.colorTitulo(),
                d.subtitulo(), d.mensaje(), d.envio(), d.coordinadores(), d.lineaCoordinadores(), d.encabezadoCoordinador(),
                d.bloques(), d.orden(), null, d.colores(), 10, 30, "", json);
        JsonNode t = tarjeta(MensajeAvance.armar(EjemploAvance.informe("Cobranza", AHORA, true), p).mensajes().get(0));
        assertTrue(t.toString().contains("Total 125/300 (42%)"));
        assertTrue(t.toString().contains("Luis Pérez: 11%"));
        assertEquals(2, t.get("msteams").get("entities").size(), "etiqueta aunque sea JSON propio");
        PlantillaAvance mala = new PlantillaAvance(com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo.AVANZADO, "", null, "", "",
                null, null, null, null, null, null, null, null, 0, 0, null, "{\"type\":\"Otra\"}");
        assertThrows(com.covinoc.wolkvox.error.ValidacionException.class, () -> ServicioAvance.validarPlantilla(mala));
    }

    @Test
    void sePartePorTamanoSinPerderAgentes() throws Exception {
        List<byte[]> pocos = MensajeAvance.armar(mixto(6), conTodosLosBloques()).mensajes();
        assertEquals(1, pocos.size());
        List<byte[]> muchos = MensajeAvance.armar(mixto(150), conTodosLosBloques()).mensajes();
        assertTrue(muchos.size() > 1, "150 agentes no caben en una sola tarjeta");
        int filas = 0;
        for (int n = 0; n < muchos.size(); n++) {
            assertTrue(muchos.get(n).length <= 28_000, "cada mensaje cabe en Teams");
            JsonNode t = tarjeta(muchos.get(n));
            assertTrue(t.toString().contains("parte " + (n + 1) + " de " + muchos.size()));
            filas += filas(t, "PENDIENTE").stream().filter(f -> f.size() == 7 && f.get(0).startsWith("6")).count();
        }
        assertEquals(150, filas, "no se pierde ningún agente al partir");
    }

    /** El mensaje de fábrica con todas las tablas visibles (también asesores y free). */
    private static PlantillaAvance conTodosLosBloques() {
        PlantillaAvance d = PlantillaAvance.porDefecto();
        List<PlantillaAvance.Bloque> b = d.bloques().stream()
                .map(x -> new PlantillaAvance.Bloque(x.tipo(), x.titulo(), true, x.columnas())).toList();
        return new PlantillaAvance(d.modo(), d.titulo(), d.colorTitulo(), d.subtitulo(), d.mensaje(), d.envio(), d.coordinadores(),
                d.lineaCoordinadores(), d.encabezadoCoordinador(), b, d.orden(), d.soloPorDebajoDe(), d.colores(), d.rojoHasta(),
                d.amarilloHasta(), d.piePagina(), d.jsonAvanzado());
    }

    @Test
    void colorRelativoComoLaEscalaDeExcel() {
        PlantillaAvance p = PlantillaAvance.porDefecto();
        assertEquals("attention", MensajeAvance.color(p, 0.0, 0, 0.4));
        assertEquals("warning", MensajeAvance.color(p, 0.2, 0, 0.4));
        assertEquals("good", MensajeAvance.color(p, 0.4, 0, 0.4));
        assertEquals("attention", MensajeAvance.color(p, 0, 0, 0));
        assertEquals("21%", MensajeAvance.pct(0.2127));
    }
}
