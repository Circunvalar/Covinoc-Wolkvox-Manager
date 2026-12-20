// Llamadas al servidor. Todas llevan la cabecera de seguridad: protege contra CSRF y le indica
// al inicio de sesión que es una llamada de la página (si la sesión venció responde 499).

const CABECERA_SEGURIDAD = { 'X-Requested-With': 'XMLHttpRequest' };
let recargando = false;

export class ErrorApi extends Error {
    constructor(mensaje, errores = [], estado = 0) {
        super(mensaje);
        this.errores = errores;
        this.estado = estado;
    }
}

async function llamar(metodo, ruta, cuerpo) {
    const opciones = { method: metodo, headers: { ...CABECERA_SEGURIDAD, Accept: 'application/json' } };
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
    if (respuesta.status === 499 || respuesta.status === 401) {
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
    if (respuesta.status === 204) return null;
    return respuesta.json();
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
};

/** URL para descargar un archivo (las descargas son GET y no necesitan la cabecera). */
export const urlDescarga = (ruta) => '/api' + ruta;
