package com.covinoc.wolkvox.avance;

import com.covinoc.wolkvox.campanas.ClienteCampanasWolkvox;
import com.covinoc.wolkvox.campanas.ConexionOperacion;
import com.covinoc.wolkvox.campanas.TipoCampana;
import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.EnCursoException;
import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.NotificacionException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.dominio.Contacto;
import com.covinoc.wolkvox.fuente.ConectorWolkvox;
import com.covinoc.wolkvox.notificacion.teams.TeamsNotificador;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.Operacion;
import com.covinoc.wolkvox.planta.PlantaActiva;
import com.covinoc.wolkvox.planta.ServicioPlanta;
import com.covinoc.wolkvox.programador.Turnos;
import com.covinoc.wolkvox.seguridad.Auditoria;
import com.covinoc.wolkvox.seguridad.CifradoSecretos;
import com.covinoc.wolkvox.seguridad.ValidadorDestinos;
import com.covinoc.wolkvox.util.Textos;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Avance de campañas preview: descarga el exporte de cada campaña (campaign_15), cuenta cargados,
 * pendientes y gestionados por agente, cruza con la planta activa y lo entrega en Excel (solo en el
 * equipo de quien lo descarga) o como tabla en Teams. Los exportes se borran al terminar de contar.
 */
@ApplicationScoped
public class ServicioAvance {

    private static final Logger LOG = Logger.getLogger(ServicioAvance.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter ARCHIVO = DateTimeFormatter.ofPattern("ddMMyyyy-HHmm");
    /** El exporte es pesado (hasta 60.000 registros por campaña): no más seguido que esto. */
    public static final int MINUTOS_MINIMOS = 15;

    public record CampanaAvance(long id, String campaignId, String nombre, boolean enAvance, String modo) {
    }

    public record Config(boolean automatico, int cadaMinutos, String horaInicio, String horaFin, boolean enlacePropio,
                         boolean hayEnlaceAlertas, LocalDateTime ultimoEnvio, String ultimoResultado,
                         LocalDateTime proximoEnvio, List<CampanaAvance> campanas) {
    }

    public record CambioCampana(long id, boolean enAvance, String modo) {
    }

    /** {@code enlace}: nuevo enlace propio (vacío o null lo deja igual); {@code quitarEnlace} vuelve al de las alertas. */
    public record CambioConfig(Boolean automatico, Integer cadaMinutos, String horaInicio, String horaFin, String enlace,
                               Boolean quitarEnlace, List<CambioCampana> campanas) {
    }

    public record Envio(int mensajes, int campanas, int agentes, List<String> avisos) {
    }

    public record ArchivoAvance(Path archivo, String nombre, List<String> avisos) {
    }

    private record Generado(InformeAvance informe, List<String> avisos) {
    }

    private final Set<Long> enCurso = ConcurrentHashMap.newKeySet();

    @Inject
    ClienteCampanasWolkvox wolkvox;

    @Inject
    ConexionOperacion conexiones;

    @Inject
    ServicioPlanta servicioPlanta;

    @Inject
    CifradoSecretos cifrado;

    @Inject
    ValidadorDestinos destinos;

    @Inject
    ConectorWolkvox conector;

    @Inject
    ConfigAlertas config;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    @Inject
    ProgramadorAvance programador;

    // =====================================================================
    // Configuración
    // =====================================================================

    public Config config(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            Operacion op = operacion(operacionId);
            List<CampanaAvance> campanas = preview(operacionId).stream()
                    .map(c -> new CampanaAvance(c.id, c.campaignId, c.nombre, c.enAvance, ModoAvance.desde(c.modoAvance).name()))
                    .toList();
            return new Config(op.avanceAutomatico, op.avanceCadaMinutos, op.avanceHoraInicio, op.avanceHoraFin,
                    op.avanceWebhookCifrado != null, op.webhookCifrado != null, op.avanceUltimoEnvio, op.avanceUltimoResultado,
                    programador.proximo(operacionId).orElse(null), campanas);
        });
    }

    public Config guardar(long operacionId, CambioConfig cambio) {
        if (cambio == null) {
            throw new ValidacionException("No llegaron cambios.");
        }
        List<String> errores = new ArrayList<>();
        if (cambio.cadaMinutos() != null) {
            String e = cambio.cadaMinutos() < MINUTOS_MINIMOS
                    ? "El avance se puede enviar como mínimo cada " + MINUTOS_MINIMOS + " minutos (el exporte de Wolkvox es pesado)."
                    : Turnos.errorPeriodicidad(cambio.cadaMinutos());
            if (e != null) {
                errores.add(e);
            }
        }
        LocalTime inicio = hora(cambio.horaInicio(), "La hora de inicio", errores);
        LocalTime fin = hora(cambio.horaFin(), "La hora de fin", errores);
        if (inicio != null && fin != null && !fin.isAfter(inicio)) {
            errores.add("La hora de fin debe ser posterior a la de inicio.");
        }
        String enlace = Textos.vacio(cambio.enlace()) ? null : cambio.enlace().trim();
        if (enlace != null) {
            try {
                destinos.validarWebhook(enlace);
            } catch (ValidacionException e) {
                errores.add(e.getMessage());
            }
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        QuarkusTransaction.requiringNew().run(() -> {
            Operacion op = operacion(operacionId);
            if (cambio.automatico() != null) {
                op.avanceAutomatico = cambio.automatico();
            }
            if (cambio.cadaMinutos() != null) {
                op.avanceCadaMinutos = cambio.cadaMinutos();
            }
            if (inicio != null) {
                op.avanceHoraInicio = cambio.horaInicio().trim();
            }
            if (fin != null) {
                op.avanceHoraFin = cambio.horaFin().trim();
            }
            if (Boolean.TRUE.equals(cambio.quitarEnlace())) {
                op.avanceWebhookCifrado = null;
            } else if (enlace != null) {
                op.avanceWebhookCifrado = cifrado.cifrar(enlace);
            }
            if (cambio.campanas() != null) {
                for (CambioCampana cc : cambio.campanas()) {
                    Campana c = Campana.findById(cc.id());
                    if (c == null || c.operacionId != operacionId) {
                        throw new NoEncontradoException("Una de las campañas ya no está registrada en esta operación.");
                    }
                    c.enAvance = cc.enAvance();
                    c.modoAvance = ModoAvance.desde(cc.modo()).name();
                }
            }
            if (op.avanceAutomatico && Campana.count("operacionId = ?1 and enAvance = true", operacionId) == 0) {
                throw new ValidacionException("Para el envío automático marca al menos una campaña en \"Incluir en el avance general\".");
            }
            if (op.avanceAutomatico && op.webhookCifrado == null && op.avanceWebhookCifrado == null) {
                throw new ValidacionException("Para el envío automático falta el enlace de Teams: agrega uno aquí o en la pestaña General.");
            }
        });
        auditoria.registrar("configurar-avance", "operacion=" + operacionId + " automatico=" + cambio.automatico()
                + " cada=" + cambio.cadaMinutos() + (enlace != null ? " enlace=nuevo" : "")
                + (Boolean.TRUE.equals(cambio.quitarEnlace()) ? " enlace=quitado" : ""));
        programador.resincronizar();
        return config(operacionId);
    }

    private static LocalTime hora(String texto, String que, List<String> errores) {
        if (texto == null) {
            return null;
        }
        try {
            return LocalTime.parse(texto.trim());
        } catch (DateTimeParseException e) {
            errores.add(que + " debe tener el formato HH:mm (por ejemplo 07:00).");
            return null;
        }
    }

    /** Si ahora está dentro del horario de envío automático de la operación. */
    static boolean enHorario(LocalTime ahora, String inicio, String fin) {
        try {
            return !ahora.isBefore(LocalTime.parse(inicio)) && !ahora.isAfter(LocalTime.parse(fin));
        } catch (DateTimeParseException | NullPointerException e) {
            return true;
        }
    }

    // =====================================================================
    // Excel y Teams
    // =====================================================================

    /** Excel del avance; {@code campanaIds} vacío = las marcadas para el avance general. */
    public ArchivoAvance excel(long operacionId, List<Long> campanaIds) throws InterruptedException, IOException {
        Generado g = generar(operacionId, campanaIds);
        Path xlsx = Files.createTempFile("avance-", ".xlsx");
        try (OutputStream out = Files.newOutputStream(xlsx)) {
            ExcelAvance.escribir(g.informe(), out);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(xlsx);
            throw e;
        }
        String base = g.informe().campanas().size() == 1
                ? g.informe().campanas().get(0).campaignId() + "-" + g.informe().campanas().get(0).nombre()
                : g.informe().operacion();
        String nombre = "Avance-preview-" + Textos.recortar(base, 80).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                + "-" + ARCHIVO.format(g.informe().fecha()) + ".xlsx";
        auditoria.registrar("avance-excel", "operacion=" + operacionId + " campanas=" + campanas(g.informe()));
        return new ArchivoAvance(xlsx, nombre, g.avisos());
    }

    /** Envía la tabla a Teams. {@code automatico}: lo pidió el programador (no un usuario). */
    public Envio enviarTeams(long operacionId, List<Long> campanaIds, boolean automatico) throws InterruptedException {
        try {
            String enlace = QuarkusTransaction.joiningExisting().call(() -> {
                Operacion op = operacion(operacionId);
                String cifradoEnlace = op.avanceWebhookCifrado != null ? op.avanceWebhookCifrado : op.webhookCifrado;
                return cifradoEnlace == null ? null : cifrado.descifrar(cifradoEnlace);
            });
            if (enlace == null) {
                throw new ValidacionException("La operación no tiene enlace de Teams. Agrégalo en Avance preview o en la pestaña General.");
            }
            Generado g = generar(operacionId, campanaIds);
            MensajeAvance.Resultado armado = MensajeAvance.armar(g.informe(), plantilla(operacionId));
            List<byte[]> mensajes = armado.mensajes();
            if (mensajes.isEmpty()) {
                throw new ValidacionException(armado.advertencias());
            }
            TeamsNotificador teams = new TeamsNotificador(destinos.validarWebhook(enlace), r -> new byte[0],
                    Duration.ofSeconds(config.teams().timeoutSegundos()), conector.http());
            for (byte[] m : mensajes) {
                teams.enviar(m);
            }
            Envio envio = new Envio(mensajes.size(), g.informe().campanas().size(),
                    g.informe().asignadas().size() + g.informe().free().size(), g.avisos());
            String resultado = "Enviado: " + envio.mensajes() + " mensaje(s), " + envio.campanas() + " campaña(s)"
                    + (g.avisos().isEmpty() ? "" : ". " + String.join(" ", g.avisos()));
            registrarEnvio(operacionId, resultado);
            auditoria.registrar(automatico ? "avance-teams-automatico" : "avance-teams",
                    "operacion=" + operacionId + " campanas=" + campanas(g.informe()) + " mensajes=" + mensajes.size());
            return envio;
        } catch (NotificacionException e) {
            registrarEnvio(operacionId, "Error: " + e.getMessage());
            throw new ValidacionException(e.getMessage());
        } catch (RuntimeException e) {
            registrarEnvio(operacionId, "Error: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            throw e;
        }
    }

    // =====================================================================
    // Editor del mensaje de Teams
    // =====================================================================

    public record VistaPrevia(List<JsonNode> tarjetas, List<Integer> bytes, List<String> advertencias) {
    }

    public record Prueba(boolean ok, String mensaje) {
    }

    public PlantillaAvance plantilla(long operacionId) {
        String json = QuarkusTransaction.joiningExisting().call(() -> operacion(operacionId).avancePlantilla);
        if (Textos.vacio(json)) {
            return PlantillaAvance.porDefecto();
        }
        try {
            return MAPPER.readValue(json, PlantillaAvance.class).normalizada();
        } catch (JsonProcessingException e) {
            LOG.warnf("Plantilla del avance de la operación %d ilegible; se usa la de fábrica", operacionId);
            return PlantillaAvance.porDefecto();
        }
    }

    public PlantillaAvance guardarPlantilla(long operacionId, PlantillaAvance plantilla) {
        PlantillaAvance p = validarPlantilla(plantilla);
        String json;
        try {
            json = MAPPER.writeValueAsString(p);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        QuarkusTransaction.requiringNew().run(() -> operacion(operacionId).avancePlantilla = json);
        auditoria.registrar("plantilla-avance", "operacion=" + operacionId + " modo=" + p.modo() + " envio=" + p.envio()
                + " coordinadores=" + (p.coordinadores().isEmpty() ? "todos" : p.coordinadores().size()));
        return p;
    }

    /** Valida la plantilla antes de guardarla o mostrarla (y la deja normalizada). */
    public static PlantillaAvance validarPlantilla(PlantillaAvance plantilla) {
        if (plantilla == null) {
            throw new ValidacionException("Falta la plantilla del mensaje.");
        }
        PlantillaAvance p = plantilla.normalizada();
        List<String> errores = new ArrayList<>();
        if (p.titulo().length() > 300 || p.subtitulo().length() > 500 || p.mensaje().length() > 2000
                || p.piePagina().length() > 500 || p.lineaCoordinadores().length() > 300
                || p.encabezadoCoordinador().length() > 300
                || p.bloques().stream().anyMatch(b -> b.titulo().length() > 200
                        || b.columnas().stream().anyMatch(c -> c.titulo().length() > 40))) {
            errores.add("Algún texto del mensaje es demasiado largo.");
        }
        if (p.coordinadores().size() > 500) {
            errores.add("Demasiados coordinadores elegidos.");
        }
        if (p.soloPorDebajoDe() != null && (p.soloPorDebajoDe() < 1 || p.soloPorDebajoDe() > 100)) {
            errores.add("El filtro de % debe estar entre 1 y 100.");
        }
        if (p.colores() == PlantillaAvance.Colores.FIJO
                && (p.rojoHasta() < 0 || p.amarilloHasta() > 100 || p.rojoHasta() > p.amarilloHasta())) {
            errores.add("Los rangos de color deben ir de 0 a 100, con el rojo por debajo del amarillo.");
        }
        if (p.modo() == com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo.VISUAL
                && p.bloques().stream().noneMatch(b -> b.visible() && b.columnas().stream().anyMatch(PlantillaAvance.Columna::visible))) {
            errores.add("Deja visible al menos una tabla con al menos una columna.");
        }
        if (p.modo() == com.covinoc.wolkvox.tarjeta.PlantillaTarjeta.Modo.AVANZADO) {
            if (p.jsonAvanzado() == null || p.jsonAvanzado().length() > 50_000) {
                errores.add("El JSON avanzado está vacío o es demasiado grande (máx. 50.000 caracteres).");
            } else {
                try {
                    MensajeAvance.leerJson(p.jsonAvanzado());
                } catch (IllegalArgumentException e) {
                    errores.add(e.getMessage());
                }
            }
        }
        if (!errores.isEmpty()) {
            throw new ValidacionException(errores);
        }
        return p;
    }

    /** Para el botón "Pasar a modo avanzado": la plantilla del modo visual como JSON editable. */
    public static String jsonDesdeVisual(PlantillaAvance plantilla) {
        PlantillaAvance p = (plantilla == null ? PlantillaAvance.porDefecto() : plantilla).normalizada();
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(MensajeAvance.generarVisual(p));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Vista previa con datos de ejemplo (no consulta Wolkvox). */
    public VistaPrevia vistaPrevia(long operacionId, PlantillaAvance plantilla) {
        PlantillaAvance p = validarPlantilla(plantilla);
        String nombre = QuarkusTransaction.joiningExisting().call(() -> operacion(operacionId).nombre);
        MensajeAvance.Resultado r = MensajeAvance.armar(
                EjemploAvance.informe(nombre, LocalDateTime.now(reloj), true, coordinadoresEjemplo(operacionId, p)), p);
        return new VistaPrevia(r.tarjetas(), r.mensajes().stream().map(b -> b.length).toList(), r.advertencias());
    }

    /** Envía el mensaje con datos de ejemplo al enlace del avance, sin etiquetar a nadie. */
    public Prueba prueba(long operacionId, PlantillaAvance plantilla) throws InterruptedException {
        PlantillaAvance p = validarPlantilla(plantilla);
        String[] datos = QuarkusTransaction.joiningExisting().call(() -> {
            Operacion op = operacion(operacionId);
            String c = op.avanceWebhookCifrado != null ? op.avanceWebhookCifrado : op.webhookCifrado;
            return new String[]{op.nombre, c == null ? null : cifrado.descifrar(c)};
        });
        if (datos[1] == null) {
            return new Prueba(false, "La operación no tiene enlace de Teams.");
        }
        MensajeAvance.Resultado r = MensajeAvance.armar(
                EjemploAvance.informe("PRUEBA · " + datos[0], LocalDateTime.now(reloj), false, coordinadoresEjemplo(operacionId, p)), p);
        if (r.mensajes().isEmpty()) {
            return new Prueba(false, String.join(" ", r.advertencias()));
        }
        try {
            TeamsNotificador teams = new TeamsNotificador(destinos.validarWebhook(datos[1]), x -> new byte[0],
                    Duration.ofSeconds(config.teams().timeoutSegundos()), conector.http());
            for (byte[] m : r.mensajes()) {
                teams.enviar(m);
            }
        } catch (NotificacionException | ValidacionException e) {
            return new Prueba(false, "No se pudo enviar: " + e.getMessage());
        }
        auditoria.registrar("prueba-avance", "operacion=" + operacionId + " mensajes=" + r.mensajes().size());
        return new Prueba(true, "Prueba enviada a Teams: " + r.mensajes().size() + " mensaje(s) con datos de ejemplo.");
    }

    /** Coordinadores de la planta activa (para elegir cuáles salen en el mensaje). */
    public List<String> coordinadores(long operacionId) {
        List<String> lista = new ArrayList<>(contactosPlanta(operacionId, true).stream().map(Contacto::nombreVisible).toList());
        lista.add(InformeAvance.SIN_PLANTA);
        return lista;
    }

    private record ContactosEnCache(long hasta, List<Contacto> contactos) {
    }

    /** La vista previa se pide en cada cambio: la planta se relee como mucho cada minuto. */
    private final java.util.Map<Long, ContactosEnCache> contactosEnCache = new ConcurrentHashMap<>();

    private List<Contacto> contactosPlanta(long operacionId, boolean releer) {
        ContactosEnCache c = contactosEnCache.get(operacionId);
        if (!releer && c != null && c.hasta() > System.currentTimeMillis()) {
            return c.contactos();
        }
        java.util.TreeMap<String, Contacto> unicos = new java.util.TreeMap<>();
        for (com.covinoc.wolkvox.dominio.Asignacion a : servicioPlanta.cargar(operacionId).asignaciones()) {
            if (a.coordinador() != null && !Textos.vacio(a.coordinador().nombreVisible())) {
                unicos.putIfAbsent(Textos.normalizar(a.coordinador().nombreVisible()), a.coordinador());
            }
        }
        List<Contacto> lista = List.copyOf(unicos.values());
        contactosEnCache.put(operacionId, new ContactosEnCache(System.currentTimeMillis() + 60_000, lista));
        return lista;
    }

    /** Coordinadores para el ejemplo: los elegidos primero; si la planta no se puede leer, inventados. */
    private List<Contacto> coordinadoresEjemplo(long operacionId, PlantillaAvance p) {
        List<Contacto> planta;
        try {
            planta = contactosPlanta(operacionId, false);
        } catch (RuntimeException e) {
            LOG.debugf("Vista previa del avance sin planta: %s", e.getMessage());
            return List.of();
        }
        List<Contacto> orden = new ArrayList<>();
        for (String elegido : p.coordinadores()) {
            planta.stream().filter(c -> Textos.normalizar(c.nombreVisible()).equals(Textos.normalizar(elegido)))
                    .findFirst().ifPresent(orden::add);
        }
        planta.stream().filter(c -> !orden.contains(c)).forEach(orden::add);
        return orden;
    }

    private void registrarEnvio(long operacionId, String resultado) {
        QuarkusTransaction.requiringNew().run(() -> {
            Operacion op = Operacion.findById(operacionId);
            if (op != null) {
                op.avanceUltimoEnvio = LocalDateTime.now(reloj);
                op.avanceUltimoResultado = Textos.recortar(resultado, 1000);
            }
        });
    }

    private static String campanas(InformeAvance i) {
        return String.join(",", i.campanas().stream().map(InformeAvance.FilaCampana::campaignId).toList());
    }

    private Generado generar(long operacionId, List<Long> campanaIds) throws InterruptedException {
        if (!enCurso.add(operacionId)) {
            throw new EnCursoException("Ya se está generando un avance de esta operación. Espera a que termine.");
        }
        try {
            ConexionOperacion.Datos op = conexiones.de(operacionId);
            List<Campana> elegidas = QuarkusTransaction.joiningExisting().call(() -> {
                List<Campana> preview = preview(operacionId);
                List<Campana> r = campanaIds == null || campanaIds.isEmpty()
                        ? preview.stream().filter(c -> c.enAvance).toList()
                        : preview.stream().filter(c -> campanaIds.contains(c.id)).toList();
                if (r.isEmpty()) {
                    throw new ValidacionException(campanaIds == null || campanaIds.isEmpty()
                            ? "No hay campañas marcadas para el avance general. Márcalas en Avance preview."
                            : "Elige al menos una campaña preview de esta operación.");
                }
                return r;
            });
            PlantaActiva planta = servicioPlanta.cargar(operacionId);
            List<String> avisos = new ArrayList<>(planta.advertencias());
            List<ConteoCampana> conteos = new ArrayList<>();
            for (Campana c : elegidas) {
                Path json = null;
                try {
                    json = Files.createTempFile("wolkvox-avance-", ".json");
                    wolkvox.descargarExporte(op.servidor(), op.token(), c.campaignId, json);
                    conteos.add(ConteoAvance.contar(c.campaignId, c.nombre, ModoAvance.desde(c.modoAvance), json));
                } catch (FuenteDatosException | IOException e) {
                    LOG.warnf("Avance: no se pudo contar la campaña %s: %s", c.campaignId, e.getMessage());
                    avisos.add("Campaña " + c.campaignId + ": " + e.getMessage());
                } finally {
                    if (json != null) {
                        try {
                            Files.deleteIfExists(json);
                        } catch (IOException e) {
                            LOG.warnf("No se pudo borrar el temporal del avance: %s", e.getMessage());
                        }
                    }
                }
            }
            if (conteos.isEmpty()) {
                throw new ValidacionException("No se pudo leer ninguna campaña de Wolkvox. " + String.join(" ", avisos));
            }
            if (planta.tamano() == 0) {
                avisos.add("La planta activa está vacía: los agentes salen sin nombre ni coordinador.");
            }
            return new Generado(InformeAvance.construir(op.nombre(), LocalDateTime.now(reloj), conteos, planta), avisos);
        } finally {
            enCurso.remove(operacionId);
        }
    }

    private static List<Campana> preview(long operacionId) {
        return Campana.deOperacion(operacionId).stream()
                .filter(c -> TipoCampana.desde(c.tipoWolkvox) == TipoCampana.PREVIEW).toList();
    }

    private static Operacion operacion(long operacionId) {
        Operacion op = Operacion.findById(operacionId);
        if (op == null) {
            throw new NoEncontradoException("La operación ya no existe.");
        }
        return op;
    }
}
