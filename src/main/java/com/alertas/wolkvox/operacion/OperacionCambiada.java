package com.alertas.wolkvox.operacion;

/**
 * Evento: se creó, cambió o borró una operación. El programador lo escucha cuando la
 * transacción se confirma, para reprogramar sus reportes automáticos al instante.
 */
public record OperacionCambiada(long operacionId) {
}
