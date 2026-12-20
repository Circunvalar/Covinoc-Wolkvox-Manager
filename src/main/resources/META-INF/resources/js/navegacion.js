// Protección de "cambios sin guardar" al cambiar de pantalla o cerrar la pestaña.

let verificar = null;

/**
 * Registra una función que devuelve true si se puede salir.
 * Recibe `silencioso = true` cuando no se puede mostrar una pregunta (al cerrar la pestaña).
 */
export function protegerSalida(fn) {
    verificar = fn;
}

export function puedeSalir(silencioso = false) {
    return !verificar || verificar(silencioso);
}

export function liberarSalida() {
    verificar = null;
}
