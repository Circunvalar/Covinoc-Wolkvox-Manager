// Campo "Vehículo": los valores de VEHICULO de la tabla de la división elegida. Si la base
// analítica no está configurada o no responde, se escribe a mano.
import { api } from '../api.js';
import { h, vaciar } from '../ui.js';

let info = null;

async function infoDivisiones() {
    if (!info) {
        try { info = await api.get('/divisiones'); } catch (e) { info = { baseConfigurada: false, faltantes: [] }; }
    }
    return info;
}

/**
 * @returns {{ el: HTMLElement, valor: () => string }} contenedor del control y lector del valor
 */
export function campoVehiculo(selectorDivision, valorInicial = '') {
    const contenedor = h('div', { class: 'campo-vehiculo' });
    const ayuda = h('span', { class: 'ayuda' });
    let control = h('input', { type: 'text', maxlength: 200, value: valorInicial || '', placeholder: 'Elige primero la división' });
    let pedido = 0;

    async function cargar() {
        const division = selectorDivision.value;
        const actual = control.value || valorInicial;
        if (!division) {
            control = h('input', { type: 'text', maxlength: 200, value: actual, placeholder: 'Elige primero la división', disabled: true });
            vaciar(contenedor, control);
            vaciar(ayuda, 'El valor de la columna VEHICULO que identifica a esta campaña.');
            return;
        }
        const yo = ++pedido;
        const datos = await infoDivisiones();
        if (!datos.baseConfigurada) {
            control = h('input', { type: 'text', maxlength: 200, value: actual, placeholder: 'Ej. CAMPAÑA NORTE' });
            vaciar(contenedor, control);
            vaciar(ayuda, 'La base analítica no está configurada (.env): escribe el VEHICULO tal como está en la tabla.');
            return;
        }
        vaciar(contenedor, h('select', { disabled: true }, h('option', {}, 'Cargando vehículos…')));
        try {
            const lista = await api.get(`/divisiones/${division}/vehiculos`);
            if (yo !== pedido) return;
            const opciones = lista.includes(actual) || !actual ? lista : [actual, ...lista];
            control = h('select', { required: true },
                h('option', { value: '', selected: !actual, disabled: true }, lista.length ? 'Elige un vehículo' : 'La tabla no tiene vehículos'),
                opciones.map(v => h('option', { value: v, selected: v === actual }, v)));
            vaciar(contenedor, control);
            vaciar(ayuda, `${lista.length} vehículo(s) en la tabla de ${division}. Solo se leen las personas de este vehículo.`);
        } catch (e) {
            if (yo !== pedido) return;
            control = h('input', { type: 'text', maxlength: 200, value: actual });
            vaciar(contenedor, control);
            vaciar(ayuda, `No se pudieron leer los vehículos (${e.message}). Escríbelo a mano.`);
        }
    }

    selectorDivision.addEventListener('change', cargar);
    cargar();
    return {
        el: h('div', { class: 'campo' }, h('label', {}, 'Vehículo (campaña en la base)'), contenedor, ayuda),
        valor: () => control.value,
    };
}
