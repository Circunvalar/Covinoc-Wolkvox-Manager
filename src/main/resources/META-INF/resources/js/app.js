// Enrutador de la página: cada pantalla es un módulo en js/vistas/.
import { api } from './api.js';
import { h, vaciar } from './ui.js';
import { puedeSalir, liberarSalida } from './navegacion.js';
import { vistaOperaciones, vistaNuevaOperacion } from './vistas/operaciones.js';
import { vistaOperacion } from './vistas/operacion.js';
import { vistaUsuarios } from './vistas/usuarios.js';
import { vistaCambiarClave } from './vistas/clave.js';
import { vistaConfiguracion } from './vistas/configuracion.js';

const contenido = document.getElementById('contenido');
let limpiarVistaActual = null;
let sesion = null;

const rutas = [
    { patron: /^#?\/?$/, vista: () => vistaOperaciones(contenido) },
    { patron: /^#\/nueva$/, vista: () => vistaNuevaOperacion(contenido) },
    { patron: /^#\/operacion\/(\d+)(?:\/([a-z]+))?$/, vista: (m) => vistaOperacion(contenido, Number(m[1]), m[2] || 'general') },
    { patron: /^#\/configuracion$/, vista: () => vistaConfiguracion(contenido, sesion) },
    { patron: /^#\/usuarios$/, vista: () => vistaUsuarios(contenido) },
    { patron: /^#\/clave$/, vista: () => vistaCambiarClave(contenido, sesion || {}, () => { location.hash = '#/'; recargarSesion(); }) },
];

let rutaAnterior = location.hash;

async function navegar() {
    if (!puedeSalir()) {
        history.replaceState(null, '', rutaAnterior || '#/');
        return;
    }
    liberarSalida();
    rutaAnterior = location.hash;
    if (typeof limpiarVistaActual === 'function') limpiarVistaActual();
    limpiarVistaActual = null;

    const enConfiguracion = location.hash.startsWith('#/configuracion');
    document.getElementById('nav-operaciones').classList.toggle('activo', !location.hash.startsWith('#/nueva') && !enConfiguracion);
    document.getElementById('nav-configuracion').classList.toggle('activo', enConfiguracion);
    const hash = location.hash || '#/';
    if (sesion?.debeCambiarClave) {
        vistaCambiarClave(contenido, sesion, () => { recargarSesion().then(navegar); });
        return;
    }
    for (const ruta of rutas) {
        const m = hash.match(ruta.patron);
        if (m) {
            vaciar(contenido, h('p', { class: 'cargando' }, 'Cargando…'));
            limpiarVistaActual = await ruta.vista(m);
            contenido.focus({ preventScroll: true });
            return;
        }
    }
    vaciar(contenido, h('div', { class: 'vacio' }, h('h2', {}, 'Página no encontrada'), h('a', { href: '#/' }, 'Volver a las operaciones')));
}

/** Muestra en la barra quién está usando la página y sus opciones (usuarios, clave, salir). */
function mostrarSesion(s) {
    const zona = document.getElementById('sesion');
    if (!s) {
        vaciar(zona);
        return;
    }
    let salir = null;
    if (s.urlSalir) {
        salir = h('a', { class: 'boton boton-chico', href: s.urlSalir }, 'Cerrar sesión');
    } else if (s.loginLocal && s.usuario) {
        salir = h('button', { class: 'boton boton-chico' }, 'Cerrar sesión');
        salir.addEventListener('click', async () => {
            try { await api.post('/acceso/salir'); } finally { location.replace('/login.html'); }
        });
    }
    vaciar(zona,
        h('span', { class: 'sesion-usuario', title: s.usuario || '' }, s.nombre),
        s.loginLocal && s.esAdmin ? h('a', { href: '#/usuarios', class: 'boton-enlace' }, 'Usuarios') : null,
        s.loginLocal && s.usuario && !s.maestro ? h('a', { href: '#/clave', class: 'boton-enlace' }, 'Mi clave') : null,
        salir);
}

async function recargarSesion() {
    try {
        sesion = await api.get('/sesion');
    } catch (e) {
        sesion = null;
    }
    mostrarSesion(sesion);
    return sesion;
}

window.addEventListener('hashchange', navegar);
window.addEventListener('beforeunload', (e) => {
    if (!puedeSalir(true)) {
        e.preventDefault();
        e.returnValue = '';
    }
});
recargarSesion().then(navegar);
