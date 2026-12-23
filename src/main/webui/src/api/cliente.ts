// Llamadas al servidor. Todas llevan la cabecera que protege contra CSRF (el servidor rechaza
// POST/PUT/DELETE sin ella). Si la sesión venció (401), se vuelve al inicio de sesión.

const CABECERA_SEGURIDAD = { 'X-Requested-With': 'XMLHttpRequest' } as const;
let recargando = false;

export class ErrorApi extends Error {
  readonly errores: string[];
  readonly estado: number;

  constructor(mensaje: string, errores: string[] = [], estado = 0) {
    super(mensaje);
    this.name = 'ErrorApi';
    this.errores = errores;
    this.estado = estado;
  }
}

/** Archivo que devolvió el servidor y que ya se descargó en el equipo del usuario. */
export interface ArchivoDescargado {
  nombre: string;
  cabeceras: Headers;
}

type Cuerpo = unknown;

async function pedir(metodo: string, ruta: string, cuerpo?: Cuerpo, archivo = false): Promise<Response> {
  const cabeceras: Record<string, string> = { ...CABECERA_SEGURIDAD, Accept: archivo ? '*/*' : 'application/json' };
  const opciones: RequestInit = { method: metodo, headers: cabeceras, credentials: 'same-origin' };
  if (cuerpo instanceof FormData) {
    opciones.body = cuerpo;
  } else if (cuerpo !== undefined) {
    cabeceras['Content-Type'] = 'application/json';
    opciones.body = JSON.stringify(cuerpo);
  }
  let respuesta: Response;
  try {
    respuesta = await fetch('/api' + ruta, opciones);
  } catch {
    throw new ErrorApi('No se pudo conectar con la aplicación. ¿Está abierta?');
  }
  if (respuesta.status === 401) {
    if (!recargando && puedeRecargar()) {
      recargando = true;
      setTimeout(() => location.replace('/login.html'), 1500);
      throw new ErrorApi('Tu sesión venció. Volviendo a iniciar sesión…', [], 401);
    }
    throw new ErrorApi('No tienes una sesión activa. Recarga la página para iniciar sesión.', [], 401);
  }
  if (!respuesta.ok) {
    let datos: { mensaje?: string; errores?: string[] } | null = null;
    try {
      datos = await respuesta.json();
    } catch {
      /* respuesta sin JSON */
    }
    throw new ErrorApi(datos?.mensaje || `Error ${respuesta.status}`, datos?.errores || [], respuesta.status);
  }
  return respuesta;
}

async function json<T>(metodo: string, ruta: string, cuerpo?: Cuerpo): Promise<T> {
  const r = await pedir(metodo, ruta, cuerpo);
  if (r.status === 204) return null as T;
  return (await r.json()) as T;
}

/** Máximo una recarga automática cada 30 s, para no entrar en un ciclo si algo está mal configurado. */
function puedeRecargar(): boolean {
  try {
    const ultima = Number(sessionStorage.getItem('alertas-recarga-sesion') || 0);
    if (Date.now() - ultima < 30000) return false;
    sessionStorage.setItem('alertas-recarga-sesion', String(Date.now()));
  } catch {
    /* sin sessionStorage: se permite una recarga */
  }
  return true;
}

/**
 * Descarga en el equipo del usuario el archivo que devolvió el servidor (no se guarda en ningún
 * otro lado) y devuelve su nombre y las cabeceras, para mostrar avisos (p. ej. exporte incompleto).
 */
async function guardarArchivo(respuesta: Response): Promise<ArchivoDescargado> {
  const codificado = respuesta.headers.get('X-Exporte-Archivo');
  const nombre = codificado ? decodeURIComponent(codificado) : 'archivo';
  const datos = await respuesta.blob();
  const url = URL.createObjectURL(datos);
  const enlace = document.createElement('a');
  enlace.href = url;
  enlace.download = nombre;
  document.body.append(enlace);
  enlace.click();
  enlace.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
  return { nombre, cabeceras: respuesta.headers };
}

export const api = {
  get: <T>(ruta: string) => json<T>('GET', ruta),
  post: <T>(ruta: string, cuerpo: Cuerpo = {}) => json<T>('POST', ruta, cuerpo),
  put: <T>(ruta: string, cuerpo: Cuerpo = {}) => json<T>('PUT', ruta, cuerpo),
  eliminar: (ruta: string) => json<null>('DELETE', ruta),
  subir: <T>(ruta: string, formulario: FormData) => json<T>('POST', ruta, formulario),
  /** POST que devuelve un archivo y lo descarga (exportes). */
  descargar: async (ruta: string, cuerpo?: Cuerpo) => guardarArchivo(await pedir('POST', ruta, cuerpo, true)),
};

/** URL para descargar un archivo (las descargas GET no necesitan la cabecera). */
export const urlDescarga = (ruta: string) => '/api' + ruta;

/** Texto del error para mostrar al usuario. */
export function textoError(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}
