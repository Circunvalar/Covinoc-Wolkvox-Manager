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
            List<byte[]> mensajes = TarjetaAvance.mensajes(g.informe());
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
