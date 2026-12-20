// Vista previa de Adaptive Cards (lo que se ve en Teams). Soporta los elementos más usados;
// lo que no soporta lo muestra como un recuadro para que se note.
import { h } from './ui.js';

const TAMANOS = { small: 'small', medium: 'medium', large: 'large', extralarge: 'extralarge' };
const ESPACIOS = ['none', 'small', 'default', 'medium', 'large', 'extralarge', 'padding'];

export function renderizarTarjeta(tarjeta) {
    const raiz = h('div', { class: 'ac-card' });
    elementos(tarjeta?.body || [], raiz);
    if (Array.isArray(tarjeta?.actions) && tarjeta.actions.length) {
        raiz.append(acciones(tarjeta.actions));
    }
    return raiz;
}

/** Envuelve la tarjeta como un mensaje de Teams. */
export function mensajeTeams(tarjeta) {
    const ahora = new Date();
    return h('div', { class: 'teams' },
        h('div', { class: 'teams-mensaje' },
            h('div', { class: 'teams-avatar', 'aria-hidden': 'true' }, 'W'),
            h('div', {},
                h('div', { class: 'teams-cabeza' }, h('strong', {}, 'Workflows'),
                    `${String(ahora.getHours()).padStart(2, '0')}:${String(ahora.getMinutes()).padStart(2, '0')}`),
                renderizarTarjeta(tarjeta))));
}

function elementos(lista, contenedor) {
    let primero = true;
    for (const item of lista) {
        if (!item || item.isVisible === false) continue;
        const el = elemento(item);
        if (!el) continue;
        espaciado(el, item, primero);
        contenedor.append(el);
        primero = false;
    }
}

function espaciado(el, item, primero) {
    const esp = String(item.spacing || 'default').toLowerCase();
    el.classList.add(primero ? 'ac-primero' : `ac-esp-${ESPACIOS.includes(esp) ? esp : 'default'}`);
    if (item.separator && !primero) el.classList.add('ac-separador');
}

function elemento(item) {
    switch (item.type) {
        case 'TextBlock': return textBlock(item);
        case 'RichTextBlock': return richText(item);
        case 'Container': return container(item);
        case 'ColumnSet': return columnSet(item);
        case 'FactSet': return factSet(item);
        case 'Image': return h('span', { class: 'ac-imagen' }, '🖼 Imagen' + (item.altText ? `: ${item.altText}` : ''));
        case 'ImageSet': return h('span', { class: 'ac-imagen' }, '🖼 Conjunto de imágenes');
        case 'Table': return tabla(item);
        case 'ActionSet': return acciones(item.actions || []);
        default: return h('div', { class: 'ac-desconocido' }, `Elemento "${item.type}" (la vista previa no lo dibuja, pero Teams sí lo mostrará)`);
    }
}

function claseTexto(item) {
    const clases = ['ac-text'];
    const tam = TAMANOS[String(item.size || '').toLowerCase()];
    if (tam) clases.push(`ac-size-${tam}`);
    const peso = String(item.weight || '').toLowerCase();
    if (peso === 'bolder' || peso === 'lighter') clases.push(`ac-weight-${peso}`);
    const color = String(item.color || '').toLowerCase();
    if (color && color !== 'default') clases.push(`ac-color-${color}`);
    if (item.isSubtle) clases.push('ac-subtle');
    const alin = String(item.horizontalAlignment || '').toLowerCase();
    if (alin === 'center' || alin === 'right') clases.push(`ac-align-${alin}`);
    if (item.wrap === false) clases.push('no-wrap');
    return clases.join(' ');
}

function textBlock(item) {
    return h('p', { class: claseTexto(item) }, textoConFormato(String(item.text ?? '')));
}

function richText(item) {
    return h('p', { class: claseTexto(item) },
        (item.inlines || []).map(i => typeof i === 'string' ? i
            : h('span', { class: claseTexto({ ...i, wrap: true }).replace('ac-text', '') }, textoConFormato(String(i.text ?? '')))));
}

/** <at>Nombre</at> -> @Nombre resaltado; **negrita** y _cursiva_ como en Teams. */
function textoConFormato(texto) {
    const partes = [];
    const patron = /<at>(.*?)<\/at>|\*\*(.+?)\*\*|(?<![\w])_(.+?)_(?![\w])/g;
    let ultimo = 0;
    let m;
    while ((m = patron.exec(texto)) !== null) {
        if (m.index > ultimo) partes.push(texto.substring(ultimo, m.index));
        if (m[1] !== undefined) partes.push(h('span', { class: 'ac-mencion' }, '@' + m[1]));
        else if (m[2] !== undefined) partes.push(h('strong', {}, m[2]));
        else partes.push(h('em', {}, m[3]));
        ultimo = patron.lastIndex;
    }
    if (ultimo < texto.length) partes.push(texto.substring(ultimo));
    return partes;
}

function container(item) {
    const estilo = String(item.style || '').toLowerCase();
    const el = h('div', { class: ['emphasis', 'good', 'attention', 'warning', 'accent'].includes(estilo) ? `ac-container-${estilo}` : '' });
    elementos(item.items || [], el);
    return el;
}

function columnSet(item) {
    const fila = h('div', { class: 'ac-columnas' });
    for (const col of item.columns || []) {
        if (!col || col.isVisible === false) continue;
        const el = h('div', { class: 'ac-columna' });
        const ancho = col.width === undefined ? 'stretch' : String(col.width).toLowerCase();
        if (ancho === 'auto') el.classList.add('ac-columna-auto');
        else if (ancho === 'stretch') el.classList.add('ac-columna-stretch');
        else if (/^\d+px$/.test(ancho)) el.style.flex = `0 0 ${ancho}`;
        else el.style.flex = `${Number(ancho) || 1} 1 0`;
        elementos(col.items || [], el);
        fila.append(el);
    }
    return fila;
}

function factSet(item) {
    return h('dl', { class: 'ac-hechos' },
        (item.facts || []).flatMap(f => [h('dt', {}, textoConFormato(String(f.title ?? ''))), h('dd', {}, textoConFormato(String(f.value ?? '')))]));
}

function tabla(item) {
    return h('table', { class: 'ac-tabla' },
        h('tbody', {}, (item.rows || []).map(fila => h('tr', {},
            (fila.cells || []).map(celda => {
                const td = h('td');
                elementos(celda.items || [], td);
                return td;
            })))));
}

function acciones(lista) {
    return h('div', { class: 'ac-acciones' },
        lista.map(a => h('button', { class: 'ac-accion', type: 'button', disabled: true, title: 'Los botones no funcionan en la vista previa' }, a.title || a.type)));
}
