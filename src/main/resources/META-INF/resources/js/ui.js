// Utilidades de interfaz. Todo el texto se inserta con textContent (nunca innerHTML),
// así ningún dato (nombres, archivos, respuestas de Wolkvox) puede inyectar código.

/** Crea un elemento: h('div', {class: 'x', onclick: fn}, 'texto', otroElemento) */
export function h(etiqueta, atributos = {}, ...hijos) {
    const el = document.createElement(etiqueta);
    for (const [clave, valor] of Object.entries(atributos || {})) {
        if (valor === null || valor === undefined || valor === false) continue;
        if (clave.startsWith('on') && typeof valor === 'function') {
            el.addEventListener(clave.substring(2), valor);
        } else if (clave === 'class') {
            el.className = valor;
        } else if (clave === 'value') {
            el.value = valor;
        } else if (clave === 'checked' || clave === 'disabled' || clave === 'selected' || clave === 'multiple') {
            el[clave] = Boolean(valor);
        } else if (clave === 'dataset') {
            Object.assign(el.dataset, valor);
        } else {
            el.setAttribute(clave, valor === true ? '' : String(valor));
        }
    }
    agregar(el, hijos);
    return el;
}

function agregar(el, hijos) {
    for (const hijo of hijos.flat(Infinity)) {
        if (hijo === null || hijo === undefined || hijo === false) continue;
        el.append(hijo instanceof Node ? hijo : document.createTextNode(String(hijo)));
    }
}

export function vaciar(el, ...hijos) {
    el.replaceChildren();
    agregar(el, hijos);
    return el;
}

// ---- Avisos flotantes ----
export function aviso(texto, tipo = '') {
    const caja = document.getElementById('avisos');
    const el = h('div', { class: `aviso-flotante ${tipo}`, role: 'status' }, texto);
    caja.append(el);
    setTimeout(() => el.remove(), tipo === 'error' ? 8000 : 4500);
}

/** Muestra un error de la API dentro de un contenedor (mensaje + lista de problemas). */
export function cajaError(error) {
    const errores = error?.errores?.length > 1 ? error.errores : [];
    return h('div', { class: 'mensaje mensaje-error', role: 'alert' },
        h('strong', {}, error?.message || String(error)),
        errores.length ? h('ul', {}, errores.map(e => h('li', {}, e))) : null);
}

export function cajaMensaje(tipo, titulo, lista = []) {
    return h('div', { class: `mensaje mensaje-${tipo}` },
        titulo ? h('strong', {}, titulo) : null,
        lista.length ? h('ul', {}, lista.map(e => h('li', {}, e))) : null);
}

// ---- Confirmación ----
export function confirmar(titulo, mensaje, { textoBoton = 'Confirmar', peligro = false, escribir = null } = {}) {
    return new Promise(resolver => {
        const entrada = escribir ? h('input', { type: 'text', 'aria-label': 'Confirmación', autocomplete: 'off' }) : null;
        const aceptar = h('button', { class: `boton ${peligro ? 'boton-peligro' : 'boton-primario'}`, disabled: Boolean(escribir) }, textoBoton);
        const cancelar = h('button', { class: 'boton' }, 'Cancelar');
        const fondo = h('div', { class: 'fondo-modal' },
            h('div', { class: 'modal', role: 'dialog', 'aria-modal': 'true' },
                h('h2', {}, titulo),
                h('p', {}, mensaje),
                escribir ? h('div', { class: 'campo' }, h('label', {}, `Escribe "${escribir}" para confirmar`), entrada) : null,
                h('div', { class: 'botones derecha' }, cancelar, aceptar)));
        const cerrar = (valor) => { fondo.remove(); document.removeEventListener('keydown', tecla); resolver(valor); };
        const tecla = (e) => { if (e.key === 'Escape') cerrar(false); };
        entrada?.addEventListener('input', () => { aceptar.disabled = entrada.value.trim() !== escribir; });
        aceptar.addEventListener('click', () => cerrar(true));
        cancelar.addEventListener('click', () => cerrar(false));
        fondo.addEventListener('click', (e) => { if (e.target === fondo) cerrar(false); });
        document.addEventListener('keydown', tecla);
        document.body.append(fondo);
        (entrada || aceptar).focus();
    });
}

// ---- Formatos ----
/** "2026-10-20T15:15:00" -> "20/10/2026 15:15" (las fechas llegan en la hora local de la operación). */
export function fechaHora(iso) {
    if (!iso) return '—';
    const [fecha, hora = ''] = iso.split('T');
    const [a, m, d] = fecha.split('-');
    return `${d}/${m}/${a} ${hora.substring(0, 5)}`;
}

export function hora(iso) {
    if (!iso) return '—';
    return (iso.split('T')[1] || '').substring(0, 5);
}

/** Minutos (con decimales) -> "0:15:00" */
export function minutosAHora(minutos) {
    const total = Math.round(Number(minutos) * 60);
    if (!Number.isFinite(total) || total <= 0) return '';
    const hh = Math.floor(total / 3600), mm = Math.floor((total % 3600) / 60), ss = total % 60;
    return `${hh}:${String(mm).padStart(2, '0')}:${String(ss).padStart(2, '0')}`;
}

const ESTADOS = {
    EXITO: ['Exitoso', 'insignia-exito', 'exito'],
    EXITO_CON_ADVERTENCIAS: ['Exitoso con avisos', 'insignia-aviso', 'aviso'],
    PARCIAL: ['Parcial', 'insignia-parcial', 'parcial'],
    ERROR: ['Error', 'insignia-error', 'error'],
    OMITIDO: ['No ejecutado', '', ''],
};

export function insigniaEstado(estado) {
    const [texto, clase] = ESTADOS[estado] || [estado, ''];
    return h('span', { class: `insignia ${clase}` }, texto);
}

export function claseResultado(estado) {
    return (ESTADOS[estado] || [])[2] || '';
}

export function debounce(fn, ms) {
    let t;
    return (...args) => { clearTimeout(t); t = setTimeout(() => fn(...args), ms); };
}

/** Campo de formulario con etiqueta y ayuda. */
export function campo(etiqueta, control, ayuda) {
    if (!control.id) control.id = 'c' + Math.random().toString(36).slice(2, 9);
    return h('div', { class: 'campo' },
        h('label', { for: control.id }, etiqueta),
        control,
        ayuda ? h('span', { class: 'ayuda' }, ayuda) : null);
}

export function casilla(texto, ayuda, atributos = {}) {
    const input = h('input', { type: 'checkbox', ...atributos });
    return { input, el: h('label', { class: 'check' }, input, h('span', {}, texto, ayuda ? h('span', { class: 'ayuda' }, ayuda) : null)) };
}

export const PERIODICIDADES = [5, 10, 15, 20, 30, 60];

export function selectorPeriodicidad(valor = 15) {
    const opciones = PERIODICIDADES.includes(valor) ? PERIODICIDADES : [...PERIODICIDADES, valor].sort((a, b) => a - b);
    return h('select', {}, opciones.map(m => h('option', { value: m, selected: m === valor }, `Cada ${m} minutos`)));
}

/** Divisiones de la empresa: cada una tiene su propia tabla de planta activa en la base analítica. */
export const DIVISIONES = [
    ['ASSET', 'ASSET'],
    ['ACTIVITY', 'ACTIVITY'],
    ['SEP', 'SEP'],
];

/** Lista desplegable de divisiones. Sin valor muestra "Elige una división". */
export function selectorDivision(valor = null) {
    return h('select', { required: true },
        h('option', { value: '', selected: !valor, disabled: true }, 'Elige una división'),
        DIVISIONES.map(([v, texto]) => h('option', { value: v, selected: v === valor }, texto)));
}
