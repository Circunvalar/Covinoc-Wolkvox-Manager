// Llamadas al servidor. Todas llevan la cabecera de seguridad que protege contra CSRF.
// Si la sesión venció (401), la página vuelve al inicio de sesión.

const CABECERA_SEGURIDAD = { 'X-Requested-With': 'XMLHttpRequest' };
let recargando = false;

export class ErrorApi extends Error {
    constructor(mensaje, errores = [], estado = 0) {
        super(mensaje);
        this.errores = errores;
        this.estado = estado;
    }
}

async function llamar(metodo, ruta, cuerpo, archivo = false) {
    const opciones = { method: metodo, headers: { ...CABECERA_SEGURIDAD, Accept: archivo ? '*/*' : 'application/json' } };
    if (cuerpo instanceof FormData) {
        opciones.body = cuerpo;
    } else if (cuerpo !== undefined) {
        opciones.headers['Content-Type'] = 'application/json';
        opciones.body = JSON.stringify(cuerpo);
    }
    let respuesta;
    try {
        respuesta = await fetch('/api' + ruta, opciones);
    } catch (e) {
        throw new ErrorApi('No se pudo conectar con la aplicación. ¿Está abierta?');
    }
    if (respuesta.status === 401) {
        if (!recargando && puedeRecargar()) {
            recargando = true;
            document.getElementById('avisos')?.append(Object.assign(document.createElement('div'), {
                className: 'aviso-flotante', textContent: 'Tu sesión venció. Volviendo a iniciar sesión…',
            }));
            setTimeout(() => location.reload(), 1500);
            throw new ErrorApi('Tu sesión venció. Volviendo a iniciar sesión…', [], respuesta.status);
        }
        throw new ErrorApi('No tienes una sesión activa. Recarga la página para iniciar sesión.', [], respuesta.status);
    }
    if (!respuesta.ok) {
        let datos = null;
        try { datos = await respuesta.json(); } catch (e) { /* respuesta sin JSON */ }
        throw new ErrorApi(datos?.mensaje || `Error ${respuesta.status}`, datos?.errores || [], respuesta.status);
    }
    if (archivo) return guardarArchivo(respuesta);
    if (respuesta.status === 204) return null;
    return respuesta.json();
}

/**
 * Descarga en el equipo del usuario el archivo que devolvió el servidor (no se guarda en ningún
 * otro lado) y devuelve su nombre y las cabeceras, para mostrar avisos (p. ej. exporte incompleto).
 */
async function guardarArchivo(respuesta) {
    const nombreCodificado = respuesta.headers.get('X-Exporte-Archivo');
    const nombre = nombreCodificado ? decodeURIComponent(nombreCodificado) : 'archivo';
    const datos = await respuesta.blob();
    const url = URL.createObjectURL(datos);
    const enlace = Object.assign(document.createElement('a'), { href: url, download: nombre });
    document.body.append(enlace);
    enlace.click();
    enlace.remove();
    setTimeout(() => URL.revokeObjectURL(url), 60000);
    return { nombre, cabeceras: respuesta.headers };
}

/** Máximo una recarga automática cada 30 s, para no entrar en un ciclo si algo está mal configurado. */
function puedeRecargar() {
    try {
        const ultima = Number(sessionStorage.getItem('alertas-recarga-sesion') || 0);
        if (Date.now() - ultima < 30000) return false;
        sessionStorage.setItem('alertas-recarga-sesion', String(Date.now()));
    } catch (e) { /* sin sessionStorage: se permite una recarga */ }
    return true;
}

export const api = {
    get: (ruta) => llamar('GET', ruta),
    post: (ruta, cuerpo = {}) => llamar('POST', ruta, cuerpo),
    put: (ruta, cuerpo = {}) => llamar('PUT', ruta, cuerpo),
    eliminar: (ruta) => llamar('DELETE', ruta),
    subir: (ruta, formData) => llamar('POST', ruta, formData),
    /** POST que devuelve un archivo y lo descarga (exportes). */
    descargar: (ruta) => llamar('POST', ruta, undefined, true),
};

/** URL para descargar un archivo (las descargas son GET y no necesitan la cabecera). */
export const urlDescarga = (ruta) => '/api' + ruta;
