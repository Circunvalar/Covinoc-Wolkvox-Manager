package com.alertas.wolkvox.seguridad;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

/**
 * Guarda los usuarios en un archivo JSON (sin motor de base de datos). Se escribe en un archivo
 * temporal y luego se reemplaza, así un corte de luz no deja el archivo a medias.
 */
public final class RepositorioUsuarios {

    private static final Logger LOG = Logger.getLogger(RepositorioUsuarios.class);

    private final Path archivo;
    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(SerializationFeature.INDENT_OUTPUT);

    public RepositorioUsuarios(Path archivo) {
        this.archivo = archivo;
    }

    public Path archivo() {
        return archivo;
    }

    public List<Usuario> leer() {
        if (!Files.exists(archivo)) {
            return new ArrayList<>();
        }
        try {
            List<Usuario> usuarios = mapper.readValue(archivo.toFile(), new TypeReference<List<Usuario>>() {
            });
            return new ArrayList<>(usuarios == null ? List.of() : usuarios);
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo leer el archivo de usuarios " + archivo.toAbsolutePath()
                    + ": " + e.getMessage(), e);
        }
    }

    public void guardar(List<Usuario> usuarios) {
        try {
            Path carpeta = archivo.toAbsolutePath().getParent();
            Files.createDirectories(carpeta);
            Path temporal = Files.createTempFile(carpeta, "usuarios", ".tmp");
            soloDueno(temporal);
            mapper.writeValue(temporal.toFile(), usuarios);
            try {
                Files.move(temporal, archivo, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporal, archivo, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo guardar el archivo de usuarios " + archivo.toAbsolutePath()
                    + ": " + e.getMessage(), e);
        }
    }

    /** En Linux/Mac solo el dueño puede leer el archivo (tiene los hashes). En Windows no aplica. */
    private static void soloDueno(Path p) {
        try {
            Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException e) {
            LOG.debugf("No se pudieron ajustar los permisos de %s: %s", p, e.getMessage());
        }
    }
}
