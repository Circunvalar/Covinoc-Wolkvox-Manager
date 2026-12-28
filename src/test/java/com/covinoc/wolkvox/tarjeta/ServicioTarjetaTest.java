package com.covinoc.wolkvox.tarjeta;

import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.notificacion.ResumenAlertas;
import com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServicioTarjetaTest {

    private ServicioTarjeta servicio;
    private final ResumenAlertas ejemplo = ServicioTarjeta.ejemplo("Ventas", LocalDateTime.of(2026, 10, 20, 15, 15));

    @BeforeEach
    void preparar() {
        servicio = new ServicioTarjeta();
        servicio.mapper = new ObjectMapper();
    }

    private static List<String> entidades(JsonNode tarjeta) {
        List<String> correos = new ArrayList<>();
        tarjeta.at("/msteams/entities").forEach(e -> correos.add(e.at("/mentioned/id").asText()));
        return correos;
    }

    @Test
    void laTarjetaPorDefectoSoloEtiquetaACoordinadores() {
        ServicioTarjeta.Renderizado r = servicio.renderizar(PlantillaTarjeta.porDefecto(), ejemplo);
        String cuerpo = r.tarjeta().get("body").toString();

        assertEquals(List.of("laura.martinez@empresa.com", "jorge.ramirez@empresa.com"), entidades(r.tarjeta()));
        assertTrue(cuerpo.contains("Coordinador: <at>Laura Martínez</at> (2) · Skills: Retención, Ventas"), cuerpo);
        assertTrue(cuerpo.contains("Coordinador: Sin coordinador en la planta activa (1) · Skills: Ventas"), cuerpo);
        assertTrue(cuerpo.contains("Ventas · skills: Ventas, Retención · 5 alerta(s) en este corte · 23 en el día · 2026-10-20 15:15 · reporte manual"), cuerpo);
        assertFalse(cuerpo.contains("<at>Ana"), "los agentes nunca se etiquetan");
        assertTrue(r.advertencias().isEmpty(), r.advertencias().toString());
        assertEquals("message", r.mensaje().get("type").asText());
    }

    @Test
    void lasDesconexionesVanAparteDebajoDeLosTiemposYSinLimite() {
        String cuerpo = servicio.renderizar(PlantillaTarjeta.porDefecto(), ejemplo).tarjeta().get("body").toString();

        String linea = "**Pedro Díaz** · desconectado desde las 11:20 · lleva 47 min";
        assertTrue(cuerpo.contains(linea), cuerpo);
        assertTrue(cuerpo.contains("Coordinador: <at>Jorge Ramírez</at> (3)"), "el grupo de Jorge cuenta su desconexión");
        int grupoJorge = cuerpo.indexOf("<at>Jorge Ramírez</at> (3)");
        assertTrue(cuerpo.indexOf("aht_time", grupoJorge) < cuerpo.indexOf("🔌 Desconexiones", grupoJorge), "debajo de los tiempos");
        assertTrue(cuerpo.indexOf("🔌 Desconexiones", grupoJorge) < cuerpo.indexOf(linea), "en su bloque");
        assertEquals(1, cuerpo.split("🔌 Desconexiones", -1).length - 1, "solo en el grupo que tiene desconexiones");
        assertTrue(cuerpo.contains("Agentes excediendo tiempos") && !cuerpo.contains("Agentes desconectados"), "con alertas, el título normal");
        assertTrue(cuerpo.contains("Excel con todas"), cuerpo);
    }

    @Test
    void tarjetaDeUnaDesconexionSolaNoMuestraLimiteNiExceso() {
        ResumenAlertas solo = new ResumenAlertas("Ventas", LocalDateTime.of(2026, 10, 20, 15, 15),
                com.covinoc.wolkvox.dominio.OrigenReporte.MANUAL,
                ejemplo.infracciones().stream().filter(i -> i.tipo() == com.covinoc.wolkvox.dominio.TipoRegla.DESCONEXION).toList(), null);
        String cuerpo = servicio.renderizar(PlantillaTarjeta.porDefecto(), solo).tarjeta().get("body").toString();

        assertTrue(cuerpo.contains("desconectado desde las 11:20 · lleva 47 min"), cuerpo);
        assertTrue(cuerpo.contains("Coordinador: <at>Jorge Ramírez</at> (1)"), cuerpo);
        assertFalse(cuerpo.contains("Límite"), cuerpo);
        assertFalse(cuerpo.contains("Exceso"), cuerpo);
        assertFalse(cuerpo.contains("00:30:00"), "no aparece el límite de 30 minutos");
        assertTrue(cuerpo.contains("\"text\":\"🔌 Agentes desconectados\""), "título propio");
        assertTrue(cuerpo.contains("\"text\":\"Ventas · 2026-10-20 15:15\""), cuerpo);
        assertFalse(cuerpo.contains("Agentes excediendo tiempos"), cuerpo);
        assertFalse(cuerpo.contains("alerta(s) en este corte"), cuerpo);
        assertFalse(cuerpo.contains("Excel con todas"), "sin pie del Excel");
    }

    /** Desconexión inventada del agente {@code id}, con ese coordinador. */
    private static com.covinoc.wolkvox.dominio.Infraccion desconexion(String id, com.covinoc.wolkvox.dominio.Contacto coord) {
        com.covinoc.wolkvox.dominio.Agente a = new com.covinoc.wolkvox.dominio.Agente(id, "Agente " + id, "Desconectado", 1800,
                com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode());
        return new com.covinoc.wolkvox.dominio.Infraccion(a, com.covinoc.wolkvox.dominio.TipoRegla.DESCONEXION, "10:00", 1800, 1800,
                new com.covinoc.wolkvox.dominio.Asignacion(id, "Agente " + id, coord), List.of("Ventas"));
    }

    private ResumenAlertas conDesconectados() {
        com.covinoc.wolkvox.dominio.Contacto jorge = new com.covinoc.wolkvox.dominio.Contacto("Jorge Ramírez", "jorge.ramirez@empresa.com");
        com.covinoc.wolkvox.dominio.Contacto laura = new com.covinoc.wolkvox.dominio.Contacto("Laura Martínez", "laura.martinez@empresa.com");
        List<com.covinoc.wolkvox.dominio.Infraccion> lista = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            lista.add(desconexion("20" + i, jorge));
        }
        lista.add(desconexion("301", laura));
        lista.add(desconexion("302", laura));
        return new ResumenAlertas("Ventas", LocalDateTime.of(2026, 10, 20, 15, 15),
                com.covinoc.wolkvox.dominio.OrigenReporte.MANUAL, lista, null);
    }

    @Test
    void maximoCincoDesconexionesPorCoordinadorYAvisaLasDemas() {
        String cuerpo = servicio.renderizar(PlantillaTarjeta.porDefecto(), conDesconectados()).tarjeta().get("body").toString();
        for (int i = 1; i <= 5; i++) {
            assertTrue(cuerpo.contains("**Agente 20" + i + "**"), "muestra las 5 primeras de Jorge");
        }
        for (int i = 6; i <= 8; i++) {
            assertFalse(cuerpo.contains("**Agente 20" + i + "**"), "no muestra la sexta en adelante");
        }
        assertTrue(cuerpo.contains("… y 3 desconectado(s) más"), cuerpo);
        assertTrue(cuerpo.contains("**Agente 301**") && cuerpo.contains("**Agente 302**"), "Laura tiene 2: salen todas");
        assertEquals(1, cuerpo.split("desconectado\\(s\\) más", -1).length - 1, "el aviso solo en el grupo de Jorge");
        assertTrue(cuerpo.contains("Coordinador: <at>Jorge Ramírez</at> (8)"), "el encabezado cuenta todas");
    }

    @Test
    void maximoDeDesconexionesConfigurableYSinAgrupar() {
        PlantillaTarjeta d = PlantillaTarjeta.porDefecto();
        PlantillaTarjeta p = new PlantillaTarjeta(d.modo(), d.titulo(), d.colorTitulo(), d.subtitulo(), d.mensaje(), false,
                d.encabezadoGrupo(), d.textoSinCoordinador(), d.columnas(), d.resaltarExceso(), d.maxFilas(), d.piePagina(),
                null, d.tituloDesconexiones(), d.lineaDesconexion(), d.tituloSoloDesconexiones(), 2, "Hay {mas_desconexiones} más");
        String cuerpo = servicio.renderizar(p, conDesconectados()).tarjeta().get("body").toString();
        assertTrue(cuerpo.contains("**Agente 201**") && cuerpo.contains("**Agente 202**") && !cuerpo.contains("**Agente 203**"));
        assertTrue(cuerpo.contains("**Agente 301**") && cuerpo.contains("**Agente 302**"), "2 por coordinador, también sin agrupar");
        assertTrue(cuerpo.contains("Hay 6 más"), cuerpo);
    }

    @Test
    void plantillaGuardadaSinMaximoUsaCinco() throws Exception {
        PlantillaTarjeta vieja = new ObjectMapper().readValue("{\"modo\":\"VISUAL\"}", PlantillaTarjeta.class).normalizada();
        assertEquals(5, vieja.maxDesconexiones());
        assertEquals(PlantillaTarjeta.TEXTO_MAS_DESCONEXIONES, vieja.textoMasDesconexiones());
    }

    @Test
    void tiempoTranscurrido() {
        assertEquals("47 min", DatosTarjeta.transcurrido(2820));
        assertEquals("1 h 35 min", DatosTarjeta.transcurrido(5700));
    }

    @Test
    void columnasTitulosYMaximoDeFilasDelEditorVisual() {
        PlantillaTarjeta d = PlantillaTarjeta.porDefecto();
        List<PlantillaTarjeta.Columna> columnas = List.of(
                new PlantillaTarjeta.Columna(PlantillaTarjeta.Campo.EXCESO, "Se pasó", true),
                new PlantillaTarjeta.Columna(PlantillaTarjeta.Campo.AGENTE, "Asesor", true));
        PlantillaTarjeta p = new PlantillaTarjeta(Modo.VISUAL, "Alerta {operacion}", PlantillaTarjeta.ColorTexto.WARNING,
                "", "", false, d.encabezadoGrupo(), d.textoSinCoordinador(), columnas, false, 2, "", null);

        String cuerpo = servicio.renderizar(p, ejemplo).tarjeta().get("body").toString();

        assertTrue(cuerpo.contains("\"text\":\"Alerta Ventas\""));
        assertTrue(cuerpo.indexOf("Se pasó") < cuerpo.indexOf("Asesor"), "respeta el orden");
        assertFalse(cuerpo.contains("Límite"), "las columnas ocultas no aparecen");
        assertTrue(cuerpo.contains("… y 3 alerta(s) más"));
    }

    @Test
    void modoAvanzadoConCoordinadoresEtiquetadosAutomaticamente() {
        PlantillaTarjeta d = PlantillaTarjeta.porDefecto();
        String json = """
                {"type":"AdaptiveCard","version":"1.4","body":[
                  {"type":"TextBlock","text":"${total_alertas} alertas en ${operacion}"},
                  {"type":"FactSet","$data":"${grupos}","facts":[{"title":"${coordinador}","value":"${cantidad}"}]}]}""";
        PlantillaTarjeta p = new PlantillaTarjeta(Modo.AVANZADO, d.titulo(), d.colorTitulo(), d.subtitulo(), d.mensaje(),
                true, d.encabezadoGrupo(), d.textoSinCoordinador(), d.columnas(), true, 25, d.piePagina(), json);

        ServicioTarjeta.Renderizado r = servicio.renderizar(p, ejemplo);

        assertEquals("5 alertas en Ventas", r.tarjeta().at("/body/0/text").asText());
        assertEquals(3, r.tarjeta().get("body").size() - 1, "un FactSet por grupo");
        assertEquals(2, entidades(r.tarjeta()).size());
    }

    @Test
    void jsonInvalidoDiceDondeEstaElError() {
        PlantillaTarjeta d = PlantillaTarjeta.porDefecto();
        PlantillaTarjeta p = new PlantillaTarjeta(Modo.AVANZADO, d.titulo(), d.colorTitulo(), d.subtitulo(), d.mensaje(),
                true, d.encabezadoGrupo(), d.textoSinCoordinador(), d.columnas(), true, 25, d.piePagina(),
                "{\n  \"type\": \"AdaptiveCard\",\n  \"body\": [ \n}");
        ValidacionException e = assertThrows(ValidacionException.class, () -> servicio.validar(p));
        assertTrue(e.getMessage().startsWith("El JSON tiene un error (línea"), e.getMessage());
    }

    @Test
    void tarjetaMuyGrandeSeRecortaParaTeams() {
        List<com.covinoc.wolkvox.dominio.Infraccion> muchas = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            muchas.addAll(ejemplo.infracciones());
        }
        ResumenAlertas grande = new ResumenAlertas("Ventas", ejemplo.fecha(), ejemplo.origen(), muchas, "x.xlsx");
        PlantillaTarjeta p = PlantillaTarjeta.porDefecto().conMaxFilas(100);

        ServicioTarjeta.Renderizado r = servicio.renderizar(p, grande);

        assertTrue(r.bytes().length <= ServicioTarjeta.LIMITE_BYTES, String.valueOf(r.bytes().length));
        assertTrue(r.filasMostradas() < 100);
        assertTrue(r.advertencias().stream().anyMatch(a -> a.contains("muy grande")));
    }
}
