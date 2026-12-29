package com.covinoc.wolkvox.campanas;

import com.covinoc.wolkvox.error.FuenteDatosException;
import com.covinoc.wolkvox.error.NoEncontradoException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.exportes.VistaExporte;
import com.covinoc.wolkvox.persistencia.Campana;
import com.covinoc.wolkvox.persistencia.ExporteCampana;
import com.covinoc.wolkvox.seguridad.Auditoria;
import io.quarkus.narayana.jta.QuarkusTransaction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Campañas de cada operación: se agregan eligiéndolas de la lista de Wolkvox o escribiendo su ID,
 * y solo se guardan si Wolkvox las reconoce con el token de la operación. Quitar una campaña no
 * la cambia en Wolkvox.
 */
@ApplicationScoped
public class ServicioCampanas {

    @Inject
    ClienteCampanasWolkvox wolkvox;

    @Inject
    ConexionOperacion conexiones;

    @Inject
    Auditoria auditoria;

    @Inject
    Clock reloj;

    public List<VistaCampana> listar(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() -> {
            conexiones.de(operacionId);
            Map<Long, ExporteCampana> ultimos = new HashMap<>();
            for (ExporteCampana e : ExporteCampana.desde(operacionId, LocalDate.now(reloj).atStartOfDay())) {
                if (e.campanaId != null) {
                    ultimos.putIfAbsent(e.campanaId, e);
                }
            }
            return Campana.deOperacion(operacionId).stream().map(c -> vista(c, ultimos.get(c.id), LocalDate.now(reloj))).toList();
        });
    }

    /** Campañas que Wolkvox tiene para el token de la operación y que aún no están registradas. */
    public List<CampanaWolkvox> disponibles(long operacionId) throws FuenteDatosException, InterruptedException {
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        Set<String> registradas = registradas(operacionId);
        return wolkvox.listar(op.servidor(), op.token()).stream()
                .filter(c -> !registradas.contains(c.campaignId()))
                .sorted((a, b) -> a.nombre().compareToIgnoreCase(b.nombre()))
                .toList();
    }

    /** Consulta en Wolkvox una campaña por su ID antes de agregarla. */
    public CampanaWolkvox consultar(long operacionId, String campaignId) throws FuenteDatosException, InterruptedException {
        String id = ClienteCampanasWolkvox.validarId(campaignId);
        ConexionOperacion.Datos op = conexiones.de(operacionId);
        return wolkvox.consultar(op.servidor(), op.token(), id).orElseThrow(() -> new NoEncontradoException(
                "La campaña " + id + " no existe en Wolkvox para esta operación (revisa el ID y que sea del mismo servidor y token)."));
    }

    public VistaCampana agregar(long operacionId, String campaignId) throws FuenteDatosException, InterruptedException {
        String id = ClienteCampanasWolkvox.validarId(campaignId);
        if (registradas(operacionId).contains(id)) {
            throw new ValidacionException("La campaña " + id + " ya está registrada en esta operación.");
        }
        CampanaWolkvox w = consultar(operacionId, id);
        return QuarkusTransaction.requiringNew().call(() -> {
            if (Campana.buscar(operacionId, id) != null) {
                throw new ValidacionException("La campaña " + id + " ya está registrada en esta operación.");
            }
            LocalDateTime ahora = LocalDateTime.now(reloj);
            Campana c = new Campana();
            c.operacionId = operacionId;
            c.campaignId = w.campaignId();
            c.nombre = w.nombre().isBlank() ? "Campaña " + w.campaignId() : w.nombre();
            c.tipoWolkvox = w.tipoWolkvox();
            c.skillId = w.skillId().isBlank() ? null : w.skillId();
            c.consultadaEn = ahora;
            c.agregadaEn = ahora;
            c.agregadaPor = auditoria.usuario();
            c.persist();
            auditoria.registrar("agregar-campana", "operacion=" + operacionId + " campana=" + c.campaignId + " (" + c.nombre + ")");
            return vista(c, null, LocalDate.now(reloj));
        });
    }

    public void quitar(long operacionId, long campanaId) {
        QuarkusTransaction.requiringNew().run(() -> {
            Campana c = Campana.findById(campanaId);
            if (c == null || c.operacionId != operacionId) {
                throw new NoEncontradoException("La campaña ya no está registrada en esta operación.");
            }
            c.delete();
            auditoria.registrar("quitar-campana", "operacion=" + operacionId + " campana=" + c.campaignId + " (" + c.nombre + ")");
        });
    }

    private static Set<String> registradas(long operacionId) {
        return QuarkusTransaction.joiningExisting().call(() ->
                Campana.deOperacion(operacionId).stream().map(c -> c.campaignId).collect(Collectors.toSet()));
    }

    static VistaCampana vista(Campana c, ExporteCampana ultimo, LocalDate hoy) {
        return new VistaCampana(c.id, c.campaignId, c.nombre, TipoCampana.desde(c.tipoWolkvox).textoArchivo(), c.tipoWolkvox,
                c.skillId, c.agregadaPor, c.agregadaEn, ultimo == null ? null : VistaExporte.de(ultimo), c.tipoMarcacion, c.activaEn(hoy));
    }

    public static final java.util.List<String> MARCACIONES = java.util.List.of("PREDICTIVA", "ROBOT", "BLASTER");

    /** Tipo de marcación de una campaña predictiva (para ESTRATEGIA MARCACION de la bitácora). */
    public VistaCampana cambiarMarcacion(long operacionId, long campanaId, String tipo) {
        String t = tipo == null ? "" : tipo.trim().toUpperCase(java.util.Locale.ROOT);
        if (!MARCACIONES.contains(t)) {
            throw new com.covinoc.wolkvox.error.ValidacionException("El tipo de marcación debe ser PREDICTIVA, ROBOT o BLASTER.");
        }
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = deOperacion(operacionId, campanaId);
            c.tipoMarcacion = t;
            auditoria.registrar("marcacion-campana", "operacion=" + operacionId + " campana=" + c.campaignId + " tipo=" + t);
            return vista(c, null, LocalDate.now(reloj));
        });
    }

    /** Marca o desmarca la campaña como activa hoy (entra al cierre del día). Se reinicia sola al cambiar el día. */
    public VistaCampana marcarActiva(long operacionId, long campanaId, boolean activa) {
        return QuarkusTransaction.requiringNew().call(() -> {
            Campana c = deOperacion(operacionId, campanaId);
            c.activaDia = activa ? LocalDate.now(reloj) : null;
            auditoria.registrar("activa-campana", "operacion=" + operacionId + " campana=" + c.campaignId + " activa=" + activa);
            return vista(c, null, LocalDate.now(reloj));
        });
    }

    private static Campana deOperacion(long operacionId, long campanaId) {
        Campana c = Campana.findById(campanaId);
        if (c == null || c.operacionId != operacionId) {
            throw new NoEncontradoException("La campaña ya no está registrada en esta operación.");
        }
        return c;
    }
}
