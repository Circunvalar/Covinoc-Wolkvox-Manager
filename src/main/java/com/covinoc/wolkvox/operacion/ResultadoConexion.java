package com.covinoc.wolkvox.operacion;

import java.util.List;

/** Resultado del botón "Probar conexión con Wolkvox". */
public record ResultadoConexion(boolean ok, int agentes, List<String> estados, String mensaje) {
}
