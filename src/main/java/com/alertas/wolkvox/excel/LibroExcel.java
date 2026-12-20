package com.alertas.wolkvox.excel;

import com.alertas.wolkvox.error.ArchivoExcelException;
import com.alertas.wolkvox.util.Textos;
import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.UnsupportedFileFormatException;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Abrir y generar libros de Excel en memoria (los archivos llegan por la página y se guardan
 * en la base de datos, no en disco), con mensajes de error entendibles.
 */
public final class LibroExcel {

    /** Límite de seguridad para archivos subidos. */
    public static final int TAMANO_MAXIMO = 10 * 1024 * 1024;

    private LibroExcel() {
    }

    /** @param nombre nombre del archivo, para los mensajes */
    public static Workbook abrir(byte[] contenido, String nombre) throws ArchivoExcelException {
        if (contenido == null || contenido.length == 0) {
            throw new ArchivoExcelException("El archivo " + nombre + " está vacío.");
        }
        if (contenido.length > TAMANO_MAXIMO) {
            throw new ArchivoExcelException("El archivo " + nombre + " es muy grande (máximo 10 MB).");
        }
        try {
            return WorkbookFactory.create(new ByteArrayInputStream(contenido));
        } catch (EncryptedDocumentException e) {
            throw new ArchivoExcelException(nombre + " tiene contraseña; guárdalo sin contraseña.", e);
        } catch (UnsupportedFileFormatException e) {
            throw new ArchivoExcelException(nombre + " no es un Excel válido (.xlsx o .xls).", e);
        } catch (IOException | RuntimeException e) {
            throw new ArchivoExcelException("No se pudo abrir " + nombre + " (¿está dañado?): " + e.getMessage(), e);
        }
    }

    public static byte[] aBytes(Workbook libro) throws ArchivoExcelException {
        try (ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new ArchivoExcelException("No se pudo generar el Excel: " + e.getMessage(), e);
        }
    }

    /** Busca una hoja por nombre sin importar mayúsculas ni tildes. */
    public static Optional<Sheet> hoja(Workbook libro, String nombre) {
        for (int i = 0; i < libro.getNumberOfSheets(); i++) {
            if (Textos.normalizar(libro.getSheetName(i)).equals(Textos.normalizar(nombre))) {
                return Optional.of(libro.getSheetAt(i));
            }
        }
        return Optional.empty();
    }

    public static Sheet hojaObligatoria(Workbook libro, String nombre, String archivo) throws ArchivoExcelException {
        return hoja(libro, nombre).orElseThrow(() -> new ArchivoExcelException(
                archivo + " no tiene la hoja '" + nombre + "'. Hojas disponibles: " + nombresHojas(libro)));
    }

    public static List<String> nombresHojas(Workbook libro) {
        List<String> nombres = new ArrayList<>();
        libro.sheetIterator().forEachRemaining(s -> nombres.add(s.getSheetName()));
        return nombres;
    }
}
