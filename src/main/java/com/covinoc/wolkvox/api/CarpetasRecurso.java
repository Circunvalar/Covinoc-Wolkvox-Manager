package com.covinoc.wolkvox.api;

import com.covinoc.wolkvox.error.ValidacionException;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.QueryParam;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Explorador de carpetas de este computador para escoger rutas desde el navegador. Solo lista nombres
 * de carpetas y de archivos .csv/.xlsx; nunca lee su contenido.
 */
@jakarta.ws.rs.Path("/api/carpetas")
public class CarpetasRecurso {

    private static final int MAXIMO = 500;

    public record Entrada(String nombre, String ruta) {
    }

    public record Listado(String ruta, String padre, List<Entrada> carpetas, List<Entrada> archivos) {
    }

    @GET
    public Listado listar(@QueryParam("ruta") String ruta) {
        if (ruta == null || ruta.isBlank()) {
            List<Entrada> raices = new ArrayList<>();
            String casa = System.getProperty("user.home");
            if (casa != null) {
                raices.add(new Entrada("Carpeta de usuario", casa));
                Path onedrive = Path.of(casa);
                try (Stream<Path> s = Files.list(onedrive)) {
                    s.filter(Files::isDirectory)
                            .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).startsWith("onedrive"))
                            .forEach(p -> raices.add(new Entrada(p.getFileName().toString(), p.toString())));
                } catch (IOException | RuntimeException ignored) {
                    // sin carpeta de usuario legible
                }
            }
            for (File r : File.listRoots()) {
                raices.add(new Entrada(r.getPath(), r.getPath()));
            }
            return new Listado("", null, raices, List.of());
        }
        Path p;
        try {
            p = Path.of(ruta.trim()).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            throw new ValidacionException("La ruta no es válida.");
        }
        if (!Files.isDirectory(p)) {
            throw new ValidacionException("La carpeta no existe en este computador.");
        }
        List<Entrada> carpetas = new ArrayList<>();
        List<Entrada> archivos = new ArrayList<>();
        try (Stream<Path> s = Files.list(p)) {
            s.filter(x -> !x.getFileName().toString().startsWith("."))
                    .sorted(Comparator.comparing(x -> x.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .limit(MAXIMO * 4L)
                    .forEach(x -> {
                        String nombre = x.getFileName().toString();
                        String n = nombre.toLowerCase(Locale.ROOT);
                        if (Files.isDirectory(x) && carpetas.size() < MAXIMO) {
                            carpetas.add(new Entrada(nombre, x.toString()));
                        } else if ((n.endsWith(".csv") || n.endsWith(".xlsx")) && !n.startsWith("~$") && archivos.size() < MAXIMO) {
                            archivos.add(new Entrada(nombre, x.toString()));
                        }
                    });
        } catch (IOException | RuntimeException e) {
            throw new ValidacionException("No se pudo abrir la carpeta (sin permiso).");
        }
        Path padre = p.getParent();
        return new Listado(p.toString(), padre == null ? "" : padre.toString(), carpetas, archivos);
    }
}
