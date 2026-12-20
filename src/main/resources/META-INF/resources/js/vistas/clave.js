// Cambiar la clave propia (obligatorio la primera vez que se entra con una clave temporal).
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, campo } from '../ui.js';

export function vistaCambiarClave(contenido, sesion, alTerminar) {
    const actual = h('input', { type: 'password', autocomplete: 'current-password', maxlength: 200 });
    const nueva = h('input', { type: 'password', autocomplete: 'new-password', maxlength: 200 });
    const repetir = h('input', { type: 'password', autocomplete: 'new-password', maxlength: 200 });
    const mensajes = h('div');
    const guardar = h('button', { type: 'submit', class: 'boton boton-primario' }, 'Cambiar clave');
    const form = h('form', { class: 'formulario' },
        h('h1', {}, 'Cambiar mi clave'),
        sesion.debeCambiarClave
            ? h('div', { class: 'mensaje mensaje-aviso' }, 'Entraste con una clave temporal. Para continuar, elige tu propia clave.')
            : null,
        campo('Clave actual', actual),
        campo('Clave nueva', nueva, 'Mínimo 8 caracteres, con letras y números.'),
        campo('Repite la clave nueva', repetir),
        mensajes,
        h('div', { class: 'botones' }, guardar));
    form.addEventListener('submit', async (e) => {
        e.preventDefault();
        vaciar(mensajes);
        if (nueva.value !== repetir.value) {
            vaciar(mensajes, cajaError(new Error('Las claves nuevas no coinciden.')));
            return;
        }
        guardar.disabled = true;
        try {
            await api.post('/acceso/clave', { actual: actual.value, nueva: nueva.value });
            aviso('Clave cambiada.', 'exito');
            alTerminar();
        } catch (err) {
            vaciar(mensajes, cajaError(err));
            guardar.disabled = false;
        }
    });
    vaciar(contenido, h('div', { class: 'tarjeta caja-estrecha' }, form));
    actual.focus();
}
