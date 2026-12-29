package com.covinoc.wolkvox.cargue;

import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Validación estricta de las bases (.csv) antes de cargarlas. Datos inventados. */
class ValidadorBaseTest {

    @TempDir
    Path carpeta;

    private static final String ENC_PDS = String.join(";", FormatoBase.PREDICTIVA.columnas());
    private static final String ENC_PREVIEW = String.join(";", FormatoBase.PREVIEW.columnas());

    /** Fila predictiva inventada: nombre, documento y tel1. */
    private static String filaPds(String nombre, String documento, String tel1) {
        List<String> v = new ArrayList<>();
        for (String c : FormatoBase.PREDICTIVA.columnas()) {
            v.add(switch (c) {
                case "customer_name" -> nombre;
                case "id_type" -> "C";
                case "customer_id" -> documento;
                case "tel1" -> tel1;
                case "tel2", "tel3" -> "0";
                case "recall" -> "20261229100000";
                default -> "";
            });
        }
        return String.join(";", v);
    }

    private static String filaPreview(String nombre, String tel1, String agente) {
        List<String> v = new ArrayList<>();
        for (String c : FormatoBase.PREVIEW.columnas()) {
            v.add(switch (c) {
                case "customer_name" -> nombre;
                case "tel1" -> tel1;
                case "agent" -> agente;
                default -> "";
            });
        }
        return String.join(";", v);
    }

    private Path archivo(String nombre, String contenido) throws Exception {
        Path p = carpeta.resolve(nombre);
        Files.writeString(p, contenido, StandardCharsets.UTF_8);
        return p;
    }

    private static boolean tieneProblema(BaseLeida b, int linea, String texto) {
        return b.problemas().stream().anyMatch(p -> p.linea() == linea && p.motivo().toLowerCase().contains(texto));
    }

    @Test
    void columnasExactas() {
        assertEquals(36, FormatoBase.PREDICTIVA.columnas().size());
        assertEquals(35, FormatoBase.PREVIEW.columnas().size());
        assertEquals("recall", FormatoBase.PREDICTIVA.columnas().get(35));
        assertEquals("agent", FormatoBase.PREVIEW.columnas().get(34));
        assertEquals(FormatoBase.PREVIEW, FormatoBase.de(com.covinoc.wolkvox.campanas.TipoCampana.PREVIEW));
    }

    @Test
    void baseCorrectaPredictiva() throws Exception {
        Path p = archivo("base.csv", ENC_PDS + "\n" + filaPds("ANA PRUEBA", "100", "9573001112233") + "\n"
                + filaPds("LUIS PRUEBA", "101", "9573004445566") + "\n" + filaPds("SOFIA PRUEBA", "102", "9576011234567") + "\n");
        BaseLeida b = ValidadorBase.validar(p, FormatoBase.PREDICTIVA);
        assertEquals(3, b.registros());
        assertTrue(b.problemas().isEmpty(), b.problemas().toString());
        assertEquals(Set.of("957"), b.troncal().prefijos());
        assertTrue(b.cargable());
        assertEquals("base.csv", b.archivo());
    }

    @Test
    void encabezadoDistinto() throws Exception {
        String malo = ENC_PREVIEW.replace(";agent", ";email");
        BaseLeida b = ValidadorBase.validar(archivo("p.csv", malo + "\n" + filaPreview("ANA", "963001112233", "1001") + "\n"),
                FormatoBase.PREVIEW);
        assertTrue(tieneProblema(b, 1, "encabezado"), b.problemas().toString());
        assertFalse(b.cargable());
    }

    @Test
    void separadorTabulacion() throws Exception {
        String enc = ENC_PDS.replace(';', '\t');
        BaseLeida b = ValidadorBase.validar(archivo("t.csv", enc + "\n" + filaPds("ANA", "1", "9573001112233").replace(';', '\t') + "\n"),
                FormatoBase.PREDICTIVA);
        assertTrue(tieneProblema(b, 1, "separador"), b.problemas().toString());
        assertFalse(b.cargable());
    }

    @Test
    void espacioJuntoAlSeparador() throws Exception {
        String f1 = filaPds("ANA ", "1", "9573001112233"); // "ANA ;" -> espacio antes del ;
        String f2 = filaPds("LUIS", "2", "9573001112233").replace("LUIS;;C", "LUIS;; C");
        BaseLeida b = ValidadorBase.validar(archivo("e.csv", ENC_PDS + "\n" + f1 + "\n" + f2 + "\n"), FormatoBase.PREDICTIVA);
        assertTrue(tieneProblema(b, 2, "espacio"), b.problemas().toString());
        assertTrue(tieneProblema(b, 3, "espacio"), b.problemas().toString());
        assertFalse(b.cargable());
    }

    @Test
    void comillas() throws Exception {
        String f = filaPds("\"ANA\"", "1", "9573001112233");
        BaseLeida b = ValidadorBase.validar(archivo("c.csv", ENC_PDS + "\n" + f + "\n"), FormatoBase.PREDICTIVA);
        assertTrue(tieneProblema(b, 2, "comillas"), b.problemas().toString());
        assertFalse(b.cargable());
    }

    @Test
    void camposDeMasYDeMenos() throws Exception {
        String bien = filaPds("ANA", "1", "9573001112233");
        BaseLeida b = ValidadorBase.validar(archivo("n.csv", ENC_PDS + "\n" + bien + ";extra\n" + bien.substring(0, bien.lastIndexOf(';')) + "\n"),
                FormatoBase.PREDICTIVA);
        assertTrue(tieneProblema(b, 2, "campos"), b.problemas().toString());
        assertTrue(tieneProblema(b, 3, "campos"), b.problemas().toString());
        assertFalse(b.cargable());
    }

    @Test
    void dosTroncalesNoCarga() throws Exception {
        BaseLeida b = ValidadorBase.validar(archivo("d.csv", ENC_PDS + "\n" + filaPds("ANA", "1", "9573001112233") + "\n"
                + filaPds("LUIS", "2", "943004445566") + "\n"), FormatoBase.PREDICTIVA);
        assertEquals(Set.of("957", "94"), b.troncal().prefijos());
        assertTrue(b.problemas().isEmpty());
        assertFalse(b.cargable(), "dos troncales: no carga");
    }

    @Test
    void numeroSinPrefijoNoCarga() throws Exception {
        BaseLeida b = ValidadorBase.validar(archivo("s.csv", ENC_PDS + "\n" + filaPds("ANA", "1", "3001112233") + "\n"),
                FormatoBase.PREDICTIVA);
        assertEquals(1, b.troncal().sinPrefijo());
        assertFalse(b.cargable());
    }

    @Test
    void telefonosEnCeroYVaciosSeIgnoran() {
        Troncal.Resultado r = Troncal.analizar(List.of("0", "", "9573001112233", " "));
        assertEquals(Set.of("957"), r.prefijos());
        assertEquals(0, r.sinPrefijo());
        assertTrue(r.unica());
    }

    @Test
    void bomYCrLf() throws Exception {
        Path p = archivo("w.csv", "\uFEFF" + ENC_PDS + "\r\n" + filaPds("ANA", "1", "9573001112233") + "\r\n");
        BaseLeida b = ValidadorBase.validar(p, FormatoBase.PREDICTIVA);
        assertTrue(b.problemas().isEmpty(), b.problemas().toString());
        assertEquals(1, b.registros());
    }

    @Test
    void windows1252() throws Exception {
        Path p = carpeta.resolve("tildes.csv");
        Files.writeString(p, ENC_PDS + "\r\n" + filaPds("MARÍA PEÑA", "1", "9573001112233") + "\r\n", Charset.forName("windows-1252"));
        BaseLeida b = ValidadorBase.validar(p, FormatoBase.PREDICTIVA);
        assertTrue(b.problemas().isEmpty(), b.problemas().toString());
        ObjectNode r = ValidadorBase.leer(p, FormatoBase.PREDICTIVA).next().get(0);
        assertEquals("MARÍA PEÑA", r.get("customer_name").asText());
    }

    @Test
    void lineaVaciaAlFinal() throws Exception {
        BaseLeida b = ValidadorBase.validar(archivo("v.csv", ENC_PDS + "\n" + filaPds("ANA", "1", "9573001112233") + "\n\n\n"),
                FormatoBase.PREDICTIVA);
        assertTrue(b.problemas().isEmpty(), b.problemas().toString());
        assertEquals(1, b.registros());
    }

    @Test
    void mapeoYBloques() throws Exception {
        StringBuilder sb = new StringBuilder(ENC_PDS).append('\n');
        for (int i = 0; i < 25_000; i++) {
            sb.append(filaPds("CLIENTE " + i, String.valueOf(i), "9573001112233")).append('\n');
        }
        Path p = archivo("grande.csv", sb.toString());
        Iterator<List<ObjectNode>> bloques = ValidadorBase.leer(p, FormatoBase.PREDICTIVA);
        List<Integer> tamanos = new ArrayList<>();
        ObjectNode primero = null;
        while (bloques.hasNext()) {
            List<ObjectNode> b = bloques.next();
            if (primero == null) {
                primero = b.get(0);
            }
            tamanos.add(b.size());
        }
        assertEquals(List.of(10_000, 10_000, 5_000), tamanos);
        assertEquals("20261229100000", primero.get("recall_date").asText());
        assertFalse(primero.has("recall"));
        assertEquals("CLIENTE 0", primero.get("customer_name").asText());

        Path pv = archivo("pv.csv", ENC_PREVIEW + "\n" + filaPreview("ANA", "963001112233", "1001") + "\n");
        ObjectNode r = ValidadorBase.leer(pv, FormatoBase.PREVIEW).next().get(0);
        assertEquals("1001", r.get("agent_id").asText());
        assertFalse(r.has("agent"));
    }
}
