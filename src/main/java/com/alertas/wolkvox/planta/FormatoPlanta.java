package com.alertas.wolkvox.planta;

import com.alertas.wolkvox.dominio.Asignacion;
import com.alertas.wolkvox.dominio.Contacto;
import com.alertas.wolkvox.error.ArchivoExcelException;
import com.alertas.wolkvox.error.PlantaException;
import com.alertas.wolkvox.excel.EstilosExcel;
import com.alertas.wolkvox.excel.FilaExcel;
import com.alertas.wolkvox.excel.LibroExcel;
import com.alertas.wolkvox.excel.TablaExcel;
import com.alertas.wolkvox.util.Textos;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Lectura del Excel de planta que se sube por la página, y su plantilla / exportación. */
public final class FormatoPlanta {

    private FormatoPlanta() {
    }

    /** Resultado de leer una planta activa. */
    public record LecturaPlanta(List<Asignacion> asignaciones, List<String> advertencias) {
    }

    /**
     * Lee la planta activa: una fila por agente. Las columnas se buscan por nombre (sin tildes ni
     * mayúsculas) y pueden estar en cualquiera de las primeras 20 filas.
     *
     * @param hoja hoja a leer; vacío = la primera
     */
    public static LecturaPlanta leer(byte[] contenido, String nombre, ColumnasPlanta columnas, Optional<String> hoja)
            throws PlantaException {
        try (Workbook libro = LibroExcel.abrir(contenido, nombre)) {
            Sheet sheet = hoja.isPresent() ? LibroExcel.hojaObligatoria(libro, hoja.get(), nombre) : libro.getSheetAt(0);
            TablaExcel tabla = TablaExcel.leer(sheet, nombre, List.of(columnas.idAgente(), columnas.coordinador()));
            return leer(tabla, columnas);
        } catch (ArchivoExcelException e) {
            throw new PlantaException(e.getMessage(), e);
        } catch (IOException e) {
            throw new PlantaException("No se pudo leer " + nombre + ": " + e.getMessage(), e);
        }
    }

    private static LecturaPlanta leer(TablaExcel tabla, ColumnasPlanta columnas) {
        List<Asignacion> asignaciones = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        int sinCoordinador = 0;
        int repetidos = 0;
        int sinCorreo = 0;
        int conSkills = 0;
        for (FilaExcel fila : tabla.filas()) {
            String id = fila.texto(columnas.idAgente());
            if (id.isEmpty()) {
                continue;
            }
            String coordinador = fila.texto(columnas.coordinador());
            if (coordinador.isEmpty()) {
                sinCoordinador++;
                continue;
            }
            if (!vistos.add(id)) {
                repetidos++;
                continue;
            }
            String correo = fila.texto(columnas.correoCoordinador());
            if (!correo.contains("@")) {
                sinCorreo++;
                correo = "";
            }
            List<String> skills = Textos.separarLista(fila.texto(columnas.skills()));
            if (!skills.isEmpty()) {
                conSkills++;
            }
            asignaciones.add(new Asignacion(id, fila.texto(columnas.nombreAgente()), new Contacto(coordinador, correo), skills));
        }

        List<String> advertencias = new ArrayList<>();
        if (!tabla.tieneColumna(columnas.correoCoordinador())) {
            advertencias.add("No tiene la columna '" + columnas.correoCoordinador()
                    + "', así que no se puede etiquetar a los coordinadores en Teams.");
        } else if (sinCorreo > 0) {
            advertencias.add(sinCorreo + " agente(s) tienen el coordinador sin correo válido; ese coordinador no se podrá etiquetar.");
        }
        if (!tabla.tieneColumna(columnas.skills())) {
            advertencias.add("No tiene la columna '" + columnas.skills() + "': las skills se toman de Wolkvox "
                    + "(pestaña Skills).");
        } else if (conSkills == 0) {
            advertencias.add("La columna '" + columnas.skills() + "' está vacía: las skills se toman de Wolkvox (pestaña Skills).");
        }
        if (sinCoordinador > 0) {
            advertencias.add(sinCoordinador + " agente(s) no tienen coordinador y no se cargaron.");
        }
        if (repetidos > 0) {
            advertencias.add(repetidos + " ID(s) de agente repetidos (se usó la primera fila).");
        }
        if (asignaciones.isEmpty()) {
            advertencias.add("No hay agentes con coordinador asignado.");
        }
        return new LecturaPlanta(asignaciones, advertencias);
    }

    /** Plantilla vacía para descargar. */
    public static byte[] plantilla(ColumnasPlanta columnas) throws ArchivoExcelException {
        return exportar(columnas, List.of());
    }

    /** Excel con el planta activa cargada actualmente (o vacío como plantilla). */
    public static byte[] exportar(ColumnasPlanta columnas, List<Asignacion> asignaciones) throws ArchivoExcelException {
        try (Workbook libro = new XSSFWorkbook()) {
            EstilosExcel estilos = new EstilosExcel(libro);
            Sheet hoja = libro.createSheet("Planta activa");
            EstilosExcel.encabezados(hoja, 0, estilos.encabezado,
                    columnas.idAgente(), columnas.nombreAgente(), columnas.coordinador(), columnas.correoCoordinador(),
                    columnas.skills());
            int r = 1;
            for (Asignacion a : asignaciones) {
                Row fila = hoja.createRow(r++);
                fila.createCell(0).setCellValue(a.idAgente());
                fila.createCell(1).setCellValue(a.nombreAgente());
                fila.createCell(2).setCellValue(a.coordinador().nombre());
                fila.createCell(3).setCellValue(a.coordinador().correo());
                fila.createCell(4).setCellValue(String.join(", ", a.skills()));
            }
            hoja.setColumnWidth(0, 14 * 256);
            hoja.setColumnWidth(1, 30 * 256);
            hoja.setColumnWidth(2, 30 * 256);
            hoja.setColumnWidth(3, 34 * 256);
            hoja.setColumnWidth(4, 40 * 256);
            hoja.createFreezePane(0, 1);
            estilos.hojaInstrucciones(libro, "Cómo llenar la planta activa",
                    "Una fila por agente. Puedes pegar aquí tu planta activa o subir la que ya tienes.",
                    "1. \"" + columnas.idAgente() + "\": el ID del agente en Wolkvox (agent_id). Obligatorio.",
                    "2. \"" + columnas.nombreAgente() + "\": opcional; se usa si el ID no coincide.",
                    "3. \"" + columnas.coordinador() + "\" y \"" + columnas.correoCoordinador() + "\": a quién se etiqueta "
                            + "en Teams cuando ese agente excede un tiempo. El correo debe ser el de Microsoft 365.",
                    "4. \"" + columnas.skills() + "\": opcional; las skills del agente separadas por coma "
                            + "(ej. Ventas, Retención). Si no las tienes, se buscan en Wolkvox desde la pestaña Skills.",
                    "5. Si tu planta activa tiene otros nombres de columnas, no las renombres: escríbelos en la página "
                            + "antes de subir el archivo. Las columnas extra se ignoran.",
                    "",
                    "Ejemplo:   1001 | Ana Gómez | Laura Martínez | laura.martinez@empresa.com | Ventas, Retención");
            return LibroExcel.aBytes(libro);
        } catch (IOException e) {
            throw new ArchivoExcelException("No se pudo crear el Excel de la planta activa: " + e.getMessage(), e);
        }
    }
}
