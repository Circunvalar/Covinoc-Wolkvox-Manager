package com.covinoc.wolkvox.cargue;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * Lee y valida una base (.csv) de forma estricta: encabezado exacto, separador {@code ;}, sin espacios
 * junto al {@code ;}, sin comillas y el mismo número de campos en cada línea. Acepta UTF-8 (con o sin
 * BOM) o Windows-1252, fines de línea \n o \r\n e ignora líneas vacías.
 */
public final class ValidadorBase {

    public static final int TAMANO_BLOQUE = 10_000;
    private static final int MAX_PROBLEMAS = 50;
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private ValidadorBase() {
    }

    public static BaseLeida validar(Path csv, FormatoBase formato) throws IOException {
        List<String> lineas = lineas(csv);
        List<BaseLeida.Problema> problemas = new ArrayList<>();
        int[] omitidos = {0};
        java.util.function.BiConsumer<Integer, String> problema = (linea, motivo) -> {
            if (problemas.size() < MAX_PROBLEMAS) {
                problemas.add(new BaseLeida.Problema(linea, motivo));
            } else {
                omitidos[0]++;
            }
        };
        String nombre = csv.getFileName().toString();
        Troncal.Acumulador troncal = new Troncal.Acumulador();
        if (lineas.isEmpty()) {
            problema.accept(1, "El archivo está vacío: falta el encabezado.");
            return new BaseLeida(nombre, formato, 0, problemas, 0, troncal.resultado());
        }
        List<String> columnas = formato.columnas();
        String encabezado = lineas.get(0);
        if (!encabezado.equals(String.join(";", columnas))) {
            if (!encabezado.contains(";") || encabezado.contains("\t")) {
                problema.accept(1, "El separador no es punto y coma (;).");
            } else {
                problema.accept(1, "El encabezado no es el de una campaña " + formato.name().toLowerCase()
                        + ": debe ser exactamente " + String.join(";", columnas.subList(0, 3)) + ";… "
                        + String.join(";", columnas.subList(columnas.size() - 2, columnas.size()))
                        + " (" + columnas.size() + " columnas).");
            }
        }
        List<Integer> telefonos = new ArrayList<>();
        for (int i = 0; i < columnas.size(); i++) {
            if (columnas.get(i).matches("tel\\d+")) {
                telefonos.add(i);
            }
        }
        int registros = 0;
        for (int n = 1; n < lineas.size(); n++) {
            String linea = lineas.get(n);
            if (linea.isEmpty()) {
                continue;
            }
            registros++;
            int numero = n + 1;
            if (linea.contains("\"")) {
                problema.accept(numero, "Tiene comillas (\").");
            }
            if (linea.contains(" ;") || linea.contains("; ")) {
                problema.accept(numero, "Tiene espacios junto al separador (;).");
            }
            String[] campos = linea.split(";", -1);
            if (campos.length != columnas.size()) {
                problema.accept(numero, "Tiene " + campos.length + " campos y deben ser " + columnas.size() + ".");
                continue;
            }
            for (int t : telefonos) {
                troncal.agregar(campos[t]);
            }
        }
        return new BaseLeida(nombre, formato, registros, problemas, omitidos[0], troncal.resultado());
    }

    /** Registros en bloques de hasta 10.000, con los nombres de campo de Wolkvox. Validar antes. */
    public static Iterator<List<ObjectNode>> leer(Path csv, FormatoBase formato) throws IOException {
        List<String> lineas = lineas(csv);
        List<String> campos = formato.columnas().stream().map(FormatoBase::campoWolkvox).toList();
        return new Iterator<>() {
            int siguiente = 1;

            private void saltarVacias() {
                while (siguiente < lineas.size() && lineas.get(siguiente).isEmpty()) {
                    siguiente++;
                }
            }

            @Override
            public boolean hasNext() {
                saltarVacias();
                return siguiente < lineas.size();
            }

            @Override
            public List<ObjectNode> next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                List<ObjectNode> bloque = new ArrayList<>(TAMANO_BLOQUE);
                while (bloque.size() < TAMANO_BLOQUE && hasNext()) {
                    String[] v = lineas.get(siguiente++).split(";", -1);
                    ObjectNode r = JsonNodeFactory.instance.objectNode();
                    for (int i = 0; i < campos.size(); i++) {
                        r.put(campos.get(i), i < v.length ? v[i] : "");
                    }
                    bloque.add(r);
                }
                return bloque;
            }
        };
    }

    /** Contar registros (líneas no vacías después del encabezado) en el bloque número {@code indice}. */
    public static int bloques(int registros) {
        return (registros + TAMANO_BLOQUE - 1) / TAMANO_BLOQUE;
    }

    static List<String> lineas(Path csv) throws IOException {
        byte[] bytes = Files.readAllBytes(csv);
        String texto;
        try {
            texto = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            texto = new String(bytes, WINDOWS_1252);
        }
        if (texto.startsWith("\uFEFF")) {
            texto = texto.substring(1);
        }
        List<String> lineas = new ArrayList<>(List.of(texto.split("\r?\n", -1)));
        while (!lineas.isEmpty() && lineas.get(lineas.size() - 1).isEmpty()) {
            lineas.remove(lineas.size() - 1);
        }
        return lineas;
    }
}
