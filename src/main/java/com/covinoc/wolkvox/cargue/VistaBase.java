package com.covinoc.wolkvox.cargue;

import java.util.List;

/** Una base de la carpeta, ya validada, para mostrar en pantalla. formato: PREDICTIVA o PREVIEW. */
public record VistaBase(String archivo, String formato, int registros, int bloques, boolean cargable, List<String> motivos,
                        String troncal) {
}
