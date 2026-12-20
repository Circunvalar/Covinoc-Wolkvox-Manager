package com.alertas.wolkvox.tarjeta;

import com.alertas.wolkvox.error.ValidacionException;
import com.alertas.wolkvox.notificacion.ResumenAlertas;
import com.alertas.wolkvox.tarjeta.PlantillaTarjeta.Modo;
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
        List<com.alertas.wolkvox.dominio.Infraccion> muchas = new ArrayList<>();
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
