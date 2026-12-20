package com.covinoc.wolkvox.planta;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.PlantaException;
import com.covinoc.wolkvox.operacion.Division;
import com.covinoc.wolkvox.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Lee la planta activa desde la base analítica de la empresa. <b>Solo lectura</b>: la conexión se
 * abre en modo de solo lectura y solo se ejecutan SELECT.
 * <p>
 * Cada división tiene su tabla (ver {@link Division}); de ella se leen únicamente DOCUMENTO,
 * NOMBRE ASESOR, COORDINADOR, VEHICULO, ESTADO y, en ASSET, "EXTENSIÓN WOLKVOX". La conexión va en
 * el .env (ALERTAS_PLANTA_BD_URL, _USUARIO, _CLAVE), nunca en el código.
 */
@ApplicationScoped
public class PlantaBaseDatos {

    private static final Logger LOG = Logger.getLogger(PlantaBaseDatos.class);

    @Inject
    ConfigAlertas config;

    /** Qué tan configurada está la conexión (para mostrarlo en la página, sin datos sensibles). */
    public record Estado(boolean configurada, List<String> faltantes) {
    }

    public Estado estado() {
        List<String> faltan = new ArrayList<>();
        ConfigAlertas.PlantaBd c = config.plantaBd();
        if (c.url().filter(s -> !s.isBlank()).isEmpty()) {
            faltan.add("ALERTAS_PLANTA_BD_URL");
        }
        if (c.usuario().filter(s -> !s.isBlank()).isEmpty()) {
            faltan.add("ALERTAS_PLANTA_BD_USUARIO");
        }
        return new Estado(faltan.isEmpty(), faltan);
    }

    /** Valores distintos de VEHICULO de la división (para elegir la campaña). */
    public List<String> vehiculos(Division division) throws PlantaException {
        String sql = "SELECT DISTINCT \"VEHICULO\" FROM " + tabla(division) + " WHERE \"VEHICULO\" IS NOT NULL";
        Set<String> vehiculos = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        consultar(sql, List.of(), rs -> {
            String v = rs.getString(1);
            if (v != null && !v.isBlank()) {
                vehiculos.add(v.trim());
            }
        });
        return List.copyOf(vehiculos);
    }

    /** Personas activas de un vehículo de la división. */
    public List<PersonaBase> personal(Division division, String vehiculo) throws PlantaException {
        String extension = division.columnaExtension().map(c -> ", \"" + c + "\"").orElse(", NULL");
        String sql = "SELECT \"DOCUMENTO\", \"NOMBRE ASESOR\", \"COORDINADOR\", \"VEHICULO\", \"ESTADO\"" + extension
                + " FROM " + tabla(division) + " WHERE \"VEHICULO\" = ?";
        List<PersonaBase> personas = new ArrayList<>();
        long t0 = System.currentTimeMillis();
        consultar(sql, List.of(vehiculo), rs -> personas.add(new PersonaBase(rs.getString(1), rs.getString(2),
                rs.getString(6), rs.getString(3), rs.getString(4), rs.getString(5))));
        List<PersonaBase> activas = activas(personas);
        if (!personas.isEmpty() && activas.isEmpty()) {
            Set<String> encontrados = new TreeSet<>();
            personas.forEach(p -> encontrados.add(p.estado().isEmpty() ? "(vacío)" : p.estado()));
            throw new PlantaException("Ninguna persona de " + division + " / " + vehiculo + " tiene un ESTADO activo ("
                    + String.join(", ", config.plantaBd().estadosActivos()) + "). Valores encontrados: "
                    + String.join(", ", encontrados) + ". Si alguno cuenta como activo, agrégalo en "
                    + "ALERTAS_PLANTA_BD_ESTADOS_ACTIVOS en el .env.");
        }
        LOG.infof("Planta %s / %s leída de la base analítica: %d persona(s) (%d activas) en %d ms",
                division, vehiculo, personas.size(), activas.size(), System.currentTimeMillis() - t0);
        return activas;
    }

    /** Personas activas de toda la división (para la lista de coordinadores). */
    public List<PersonaBase> personal(Division division) throws PlantaException {
        String sql = "SELECT \"DOCUMENTO\", \"NOMBRE ASESOR\", \"COORDINADOR\", \"VEHICULO\", \"ESTADO\" FROM "
                + tabla(division);
        List<PersonaBase> personas = new ArrayList<>();
        consultar(sql, List.of(), rs -> personas.add(new PersonaBase(rs.getString(1), rs.getString(2), null,
                rs.getString(3), rs.getString(4), rs.getString(5))));
        return activas(personas);
    }

    private List<PersonaBase> activas(List<PersonaBase> personas) {
        Set<String> estados = config.plantaBd().estadosActivos().stream()
                .map(Textos::normalizar).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        if (estados.isEmpty()) {
            return personas;
        }
        return personas.stream().filter(p -> estados.contains(Textos.normalizar(p.estado()))).toList();
    }

    private String tabla(Division division) throws PlantaException {
        String esquema = config.plantaBd().esquema().trim();
        if (!esquema.matches("[A-Za-z_][A-Za-z0-9_]{0,62}")) {
            throw new PlantaException("ALERTAS_PLANTA_BD_ESQUEMA no es un nombre de esquema válido.");
        }
        return esquema + "." + division.tablaPlanta();
    }

    @FunctionalInterface
    private interface LectorFila {
        void leer(ResultSet rs) throws SQLException;
    }

    private void consultar(String sql, List<String> parametros, LectorFila lector) throws PlantaException {
        Estado estado = estado();
        if (!estado.configurada()) {
            throw new PlantaException("La base de datos de la planta activa no está configurada. Falta en el .env: "
                    + String.join(", ", estado.faltantes()) + ".");
        }
        ConfigAlertas.PlantaBd c = config.plantaBd();
        String url = c.url().orElseThrow().trim();
        if (!url.startsWith("jdbc:postgresql:")) {
            throw new PlantaException("ALERTAS_PLANTA_BD_URL debe ser una URL jdbc:postgresql://servidor:puerto/base");
        }
        Properties props = new Properties();
        props.setProperty("user", c.usuario().orElseThrow());
        c.clave().ifPresent(clave -> props.setProperty("password", clave));
        props.setProperty("connectTimeout", String.valueOf(c.timeoutSegundos()));
        props.setProperty("socketTimeout", String.valueOf(c.timeoutSegundos() * 2));
        props.setProperty("ApplicationName", "covinoc-wolkvox-manager");
        props.setProperty("readOnly", "true");

        try (Connection con = DriverManager.getConnection(url, props)) {
            con.setReadOnly(true);
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setQueryTimeout(c.timeoutSegundos());
                ps.setMaxRows(100_000);
                for (int i = 0; i < parametros.size(); i++) {
                    ps.setString(i + 1, parametros.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        lector.leer(rs);
                    }
                }
            }
        } catch (SQLException e) {
            LOG.warnf("No se pudo leer la base analítica: SQLSTATE=%s %s", e.getSQLState(), e.getMessage());
            throw new PlantaException(mensaje(e), e);
        }
    }

    /** Mensaje entendible según el código SQLSTATE (sin mostrar la URL ni el usuario). */
    static String mensaje(SQLException e) {
        String estado = e.getSQLState() == null ? "" : e.getSQLState();
        String base = "No se pudo leer la planta activa de la base de datos: ";
        if (estado.startsWith("08")) {
            return base + "no hay conexión con el servidor. Revisa ALERTAS_PLANTA_BD_URL y la red.";
        }
        if (estado.equals("28P01") || estado.startsWith("28")) {
            return base + "usuario o clave incorrectos. Revisa ALERTAS_PLANTA_BD_USUARIO y ALERTAS_PLANTA_BD_CLAVE.";
        }
        if (estado.equals("3D000")) {
            return base + "la base de datos no existe. Revisa ALERTAS_PLANTA_BD_URL.";
        }
        if (estado.equals("42P01") || estado.equals("42703")) {
            return base + "la tabla o una columna no existe. Revisa ALERTAS_PLANTA_BD_ESQUEMA.";
        }
        if (estado.startsWith("42")) {
            return base + "el usuario no tiene permiso de lectura sobre la tabla.";
        }
        if (estado.equals("57014")) {
            return base + "la consulta tardó demasiado.";
        }
        return base + Textos.recortar(e.getMessage(), 200);
    }
}
