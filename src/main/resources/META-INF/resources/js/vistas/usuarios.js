// Usuarios del inicio de sesión local (solo administradores). El usuario maestro viene del
// archivo .env y no se puede cambiar desde aquí.
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, campo, confirmar, fechaHora } from '../ui.js';

const ROLES = { ADMIN: 'Administrador', OPERADOR: 'Operador' };

export async function vistaUsuarios(contenido) {
    let lista;
    try {
        lista = await api.get('/usuarios');
    } catch (e) {
        vaciar(contenido, cajaError(e));
        return;
    }
    const tabla = h('div');
    const recargar = async () => {
        lista = await api.get('/usuarios');
        vaciar(tabla, tablaUsuarios(lista, recargar));
    };
    vaciar(tabla, tablaUsuarios(lista, recargar));

    vaciar(contenido,
        h('div', { class: 'encabezado-pagina' }, h('div', {},
            h('h1', {}, 'Usuarios'),
            h('p', {}, 'Quiénes pueden entrar a la aplicación. Los usuarios se guardan en un archivo del servidor con la clave cifrada.'))),
        h('div', { class: 'tarjeta' }, tabla),
        h('div', { class: 'tarjeta' }, formularioNuevo(recargar)));
}

function tablaUsuarios(lista, recargar) {
    return h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
        h('thead', {}, h('tr', {}, ['Usuario', 'Nombre', 'Rol', 'Estado', 'Último ingreso', 'Creado por', ''].map(t => h('th', {}, t)))),
        h('tbody', {}, lista.map(u => h('tr', {},
            h('td', { class: 'mono' }, u.usuario),
            h('td', {}, u.nombre),
            h('td', {}, u.maestro ? 'Maestro (.env)' : ROLES[u.rol]),
            h('td', {}, u.activo ? (u.debeCambiarClave ? 'Debe cambiar la clave' : 'Activo') : h('span', { class: 'insignia insignia-error' }, 'Inactivo')),
            h('td', {}, u.ultimoIngreso ? fechaHora(u.ultimoIngreso) : '—'),
            h('td', { class: 'detalle' }, u.creadoPor || '—'),
            h('td', {}, u.maestro ? h('span', { class: 'detalle' }, 'Se cambia en el .env') : acciones(u, recargar)))))));
}

function acciones(u, recargar) {
    const ejecutar = async (boton, fn, exito) => {
        boton.disabled = true;
        try {
            await fn();
            aviso(exito, 'exito');
            await recargar();
        } catch (e) {
            aviso(e.message, 'error');
            boton.disabled = false;
        }
    };
    const activar = h('button', { class: 'boton boton-chico' }, u.activo ? 'Desactivar' : 'Activar');
    activar.addEventListener('click', () => ejecutar(activar,
        () => api.put(`/usuarios/${encodeURIComponent(u.usuario)}`, { activo: !u.activo }),
        u.activo ? 'Usuario desactivado.' : 'Usuario activado.'));
    const rol = h('button', { class: 'boton boton-chico' }, u.rol === 'ADMIN' ? 'Hacer operador' : 'Hacer administrador');
    rol.addEventListener('click', () => ejecutar(rol,
        () => api.put(`/usuarios/${encodeURIComponent(u.usuario)}`, { rol: u.rol === 'ADMIN' ? 'OPERADOR' : 'ADMIN' }),
        'Rol cambiado.'));
    const clave = h('button', { class: 'boton boton-chico' }, 'Clave temporal');
    clave.addEventListener('click', async () => {
        const temporal = generarClave();
        if (!await confirmar('Poner clave temporal', `La nueva clave temporal de ${u.usuario} será: ${temporal} — cópiala y entrégasela; `
            + 'deberá cambiarla al entrar. Sus sesiones abiertas se cerrarán.', { textoBoton: 'Poner clave' })) return;
        ejecutar(clave, () => api.post(`/usuarios/${encodeURIComponent(u.usuario)}/clave`, { clave: temporal }), 'Clave temporal puesta.');
    });
    const eliminar = h('button', { class: 'boton boton-chico boton-peligro' }, 'Eliminar');
    eliminar.addEventListener('click', async () => {
        if (!await confirmar('Eliminar usuario', `Se eliminará el usuario ${u.usuario}.`, { textoBoton: 'Eliminar', peligro: true })) return;
        ejecutar(eliminar, () => api.eliminar(`/usuarios/${encodeURIComponent(u.usuario)}`), 'Usuario eliminado.');
    });
    return h('div', { class: 'botones' }, activar, rol, clave, eliminar);
}

function formularioNuevo(recargar) {
    const usuario = h('input', { type: 'text', maxlength: 60, autocomplete: 'off', autocapitalize: 'none', placeholder: 'ej. ana.gomez' });
    const nombre = h('input', { type: 'text', maxlength: 100, autocomplete: 'off' });
    const rol = h('select', {}, Object.entries(ROLES).map(([v, t]) => h('option', { value: v, selected: v === 'OPERADOR' }, t)));
    const clave = h('input', { type: 'text', maxlength: 200, autocomplete: 'off', value: generarClave() });
    const mensajes = h('div');
    const crear = h('button', { type: 'submit', class: 'boton boton-primario' }, '+ Crear usuario');
    const form = h('form', { class: 'formulario' },
        h('h2', {}, 'Nuevo usuario'),
        h('div', { class: 'fila-campos' },
            campo('Usuario', usuario, 'Letras sin tildes, números, punto, guion o @.'),
            campo('Nombre', nombre),
            campo('Rol', rol, 'Los administradores también pueden crear usuarios.'),
            campo('Clave temporal', clave, 'Entrégasela a la persona: deberá cambiarla al entrar.')),
        mensajes,
        h('div', { class: 'botones' }, crear));
    form.addEventListener('submit', async (e) => {
        e.preventDefault();
        crear.disabled = true;
        vaciar(mensajes);
        try {
            await api.post('/usuarios', { usuario: usuario.value, nombre: nombre.value, rol: rol.value, clave: clave.value });
            aviso(`Usuario ${usuario.value} creado. Clave temporal: ${clave.value}`, 'exito');
            usuario.value = '';
            nombre.value = '';
            clave.value = generarClave();
            await recargar();
        } catch (err) {
            vaciar(mensajes, cajaError(err));
        } finally {
            crear.disabled = false;
        }
    });
    return form;
}

/** Clave temporal aleatoria de 12 caracteres con letras y números. */
function generarClave() {
    const letras = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ';
    const numeros = '23456789';
    const todos = letras + numeros;
    const azar = new Uint32Array(12);
    crypto.getRandomValues(azar);
    let clave = letras[azar[0] % letras.length] + numeros[azar[1] % numeros.length];
    for (let i = 2; i < azar.length; i++) clave += todos[azar[i] % todos.length];
    return clave;
}
