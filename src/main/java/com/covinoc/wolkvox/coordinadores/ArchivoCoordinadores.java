package com.covinoc.wolkvox.coordinadores;

import com.covinoc.wolkvox.config.ConfigAlertas;
import com.covinoc.wolkvox.error.ArchivoExcelException;
import com.covinoc.wolkvox.error.ValidacionException;
import com.covinoc.wolkvox.excel.LibroExcel;
import com.covinoc.wolkvox.util.Textos;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jboss.logging.Logger;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Correos de los coordinadores en un Excel local (datos/coordinadores.xlsx) que se puede abrir y
 * corregir a mano. Hay un solo correo por nombre de coordinador (sin tildes ni mayúsculas). Si
 * alguien edita el archivo, la aplicación lo vuelve a leer en la siguiente consulta.
 */
@ApplicationScoped
public class ArchivoCoordinadores {

    private static final Logger LOG = Logger.getLogger(ArchivoCoordinadores.class);
    static final String HOJA = "Coordinadores";
    static final List<String> COLUMNAS = List.of("Coordinador", "Correo", "División", "Vehículos");

    /** Una fila del archivo. División y vehículos son informativos (los llena la aplicación). */
    public record Fila(String coordinador, String correo, String division, String vehiculos) {
    }

    @Inject
    ConfigAlertas config;

    private Map<String, Fila> cache = Map.of();
    private FileTime leidoEn;

    Path ruta() {
        return Path.of(config.archivos().coordinadores());
    }

    /** Filas del archivo por nombre normalizado. Vacío si el archivo no existe todavía. */
    public synchronized Map<String, Fila> leer() {
        Path ruta = ruta();
        try {
            if (!Files.exists(ruta)) {
                cache = Map.of();
                leidoEn = null;
                return cache;
            }
            FileTime modificado = Files.getLastModifiedTime(ruta);
            if (modificado.equals(leidoEn)) {
                return cache;
            }
            Map<String, Fila> filas = new LinkedHashMap<>();
            try (Workbook libro = LibroExcel.abrir(Files.readAllBytes(ruta), ruta.getFileName().toString())) {
                Sheet hoja = Optional.ofNullable(libro.getSheet(HOJA)).orElse(libro.getSheetAt(0));
                DataFormatter formato = new DataFormatter();
                for (int i = 1; i <= hoja.getLastRowNum(); i++) {
                    Row fila = hoja.getRow(i);
                    if (fila == null) {
                        continue;
                    }
                    String nombre = texto(formato, fila, 0);
                    if (nombre.isEmpty()) {
                        continue;
                    }
                    filas.putIfAbsent(Textos.normalizar(nombre), new Fila(nombre, texto(formato, fila, 1),
                            texto(formato, fila, 2), texto(formato, fila, 3)));
                }
            }
            cache = Map.copyOf(filas);
            leidoEn = modificado;
            return cache;
        } catch (IOException | ArchivoExcelException e) {
            LOG.warnf("No se pudo leer %s: %s", ruta, e.getMessage());
            return cache;
        }
    }

    /** Correo guardado para un coordinador (por nombre, sin tildes ni mayúsculas). */
    public Optional<String> correo(String coordinador) {
        if (Textos.vacio(coordinador)) {
            return Optional.empty();
        }
        return Optional.ofNullable(leer().get(Textos.normalizar(coordinador)))
                .map(Fila::correo).filter(c -> c.contains("@"));
    }

    /**
     * Reescribe el archivo con estas filas (una por coordinador). Si el archivo está abierto en
     * Excel no se puede escribir: se avisa para cerrarlo.
     */
    public synchronized void guardar(Collection<Fila> filas) {
        Path ruta = ruta();
        try (Workbook libro = new XSSFWorkbook()) {
            Sheet hoja = libro.createSheet(HOJA);
            CellStyle titulo = libro.createCellStyle();
            Font negrita = libro.createFont();
            negrita.setBold(true);
            titulo.setFont(negrita);
            Row cabecera = hoja.createRow(0);
            for (int i = 0; i < COLUMNAS.size(); i++) {
                Cell c = cabecera.createCell(i);
                c.setCellValue(COLUMNAS.get(i));
                c.setCellStyle(titulo);
            }
            int n = 1;
            for (Fila f : ordenar(filas)) {
                Row r = hoja.createRow(n++);
                r.createCell(0).setCellValue(f.coordinador());
                r.createCell(1).setCellValue(f.correo() == null ? "" : f.correo());
                r.createCell(2).setCellValue(f.division() == null ? "" : f.division());
                r.createCell(3).setCellValue(f.vehiculos() == null ? "" : f.vehiculos());
            }
            hoja.createFreezePane(0, 1);
            hoja.setColumnWidth(0, 40 * 256);
            hoja.setColumnWidth(1, 40 * 256);
            hoja.setColumnWidth(2, 14 * 256);
            hoja.setColumnWidth(3, 50 * 256);
            if (n > 1) {
                hoja.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(0, n - 1, 0, COLUMNAS.size() - 1));
            }
            byte[] contenido = LibroExcel.aBytes(libro);
            if (ruta.getParent() != null) {
                Files.createDirectories(ruta.getParent());
            }
            Path temporal = ruta.resolveSibling(ruta.getFileName() + ".tmp");
            Files.write(temporal, contenido);
            try {
                Files.move(temporal, ruta, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                Files.move(temporal, ruta, StandardCopyOption.REPLACE_EXISTING);
            }
            leidoEn = null;
        } catch (FileSystemException e) {
            throw new ValidacionException("No se pudo guardar " + ruta.getFileName()
                    + ". Si lo tienes abierto en Excel, ciérralo e intenta de nuevo.");
        } catch (IOException | ArchivoExcelException e) {
            LOG.errorf(e, "No se pudo guardar %s", ruta);
            throw new ValidacionException("No se pudo guardar " + ruta.getFileName() + ": " + e.getMessage());
        }
    }

    /** El archivo tal como está en disco, para descargarlo. */
    public Optional<byte[]> contenido() {
        try {
            return Files.exists(ruta()) ? Optional.of(Files.readAllBytes(ruta())) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static List<Fila> ordenar(Collection<Fila> filas) {
        List<Fila> lista = new ArrayList<>(filas);
        lista.sort((a, b) -> Textos.normalizar(a.coordinador()).compareTo(Textos.normalizar(b.coordinador())));
        return lista;
    }

    private static String texto(DataFormatter formato, Row fila, int columna) {
        Cell c = fila.getCell(columna);
        return c == null ? "" : formato.formatCellValue(c).trim();
    }
}
