// Pestaña Reglas: estados y métricas con su tiempo límite (las "alertas" de la operación).
import { api, urlDescarga } from '../api.js';
import { protegerSalida } from '../navegacion.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, minutosAHora } from '../ui.js';

const METRICAS_WOLKVOX = ['acw_time', 'aht_time', 'ring_time', 'ready_time', 'inbound_time'];

export async function vistaReglas(cuerpo, op, recargarCabecera) {
    let datos;
    try {
        datos = await api.get(`/operaciones/${op.id}/reglas`);
    } catch (e) {
        vaciar(cuerpo, cajaError(e));
        return;
    }
    let estados = datos.estados.map(r => ({ ...r }));
    let metricas = datos.metricas.map(r => ({ ...r }));
    let original = JSON.stringify({ estados, metricas });
    const sucio = () => JSON.stringify({ estados, metricas }) !== original;
    protegerSalida((silencioso) => !sucio() || (!silencioso && confirm('Hay cambios sin guardar en las reglas. ¿Salir igual?')));

    const mensajes = h('div');
    const estadoGuardado = h('span', { class: 'estado-guardado' });
    const tablaEstados = h('div');
    const tablaMetricas = h('div');

    const marcar = () => {
        estadoGuardado.textContent = sucio() ? '● Cambios sin guardar' : 'Todo guardado';
        estadoGuardado.classList.toggle('pendiente', sucio());
    };

    const dibujar = () => {
        vaciar(tablaEstados, tabla(estados, 'Estado', 'Ej. Break', null, dibujar, marcar));
        vaciar(tablaMetricas, tabla(metricas, 'Métrica', 'Ej. acw_time', 'metricas-wolkvox', dibujar, marcar));
        marcar();
    };

    const agregar = (lista, nombre = '', minutos = 15) => {
        lista.push({ nombre, minutos, activa: true, notas: '' });
        dibujar();
        const entradas = (lista === estados ? tablaEstados : tablaMetricas).querySelectorAll('input[type=text]');
        entradas[entradas.length - 2]?.focus();
    };

    const vistos = datos.estadosVistos || [];
    const chipsVistos = () => {
        const faltan = vistos.filter(v => !estados.some(e => e.nombre.trim().toLowerCase() === v.toLowerCase()));
        if (!vistos.length) return h('p', { class: 'ayuda' }, 'Cuando corra el primer reporte, aquí aparecerán los estados que llegan de Wolkvox para agregarlos con un clic.');
        if (!faltan.length) return h('p', { class: 'ayuda' }, 'Todos los estados que llegaron de Wolkvox ya tienen regla.');
        return h('div', {}, h('p', { class: 'ayuda' }, 'Estados que llegaron de Wolkvox en el último reporte (clic para agregar):'),
            h('div', { class: 'chips' }, faltan.map(v => h('button', { class: 'chip', type: 'button', onclick: () => agregar(estados, v) }, '+ ' + v))));
    };
    const zonaVistos = h('div');
    const redibujarVistos = () => vaciar(zonaVistos, chipsVistos());

    const guardar = h('button', { class: 'boton boton-primario' }, 'Guardar reglas');
    guardar.addEventListener('click', async () => {
        guardar.disabled = true;
        vaciar(mensajes);
        try {
            const r = await api.put(`/operaciones/${op.id}/reglas`, { estados, metricas, estadosVistos: [], advertencias: [] });
            estados = r.estados.map(x => ({ ...x }));
            metricas = r.metricas.map(x => ({ ...x }));
            original = JSON.stringify({ estados, metricas });
            dibujar();
            redibujarVistos();
            aviso('Reglas guardadas. Se usan desde el próximo reporte.', 'exito');
            await recargarCabecera();
        } catch (e) {
            vaciar(mensajes, cajaError(e));
        } finally {
            guardar.disabled = false;
        }
    });

    const archivo = h('input', { type: 'file', accept: '.xlsx,.xls', hidden: true });
    archivo.addEventListener('change', async () => {
        if (!archivo.files.length) return;
        if (sucio() && !confirm('Importar reemplaza las reglas actuales y se perderán los cambios sin guardar. ¿Continuar?')) {
            archivo.value = '';
            return;
        }
        const form = new FormData();
        form.append('archivo', archivo.files[0]);
        vaciar(mensajes);
        try {
            const r = await api.subir(`/operaciones/${op.id}/reglas/excel`, form);
            estados = r.estados.map(x => ({ ...x }));
            metricas = r.metricas.map(x => ({ ...x }));
            original = JSON.stringify({ estados, metricas });
            dibujar();
            redibujarVistos();
            vaciar(mensajes, r.advertencias?.length
                ? cajaMensaje('aviso', 'Reglas importadas. Algunas filas se ignoraron:', r.advertencias)
                : cajaMensaje('exito', 'Reglas importadas.'));
            await recargarCabecera();
        } catch (e) {
            vaciar(mensajes, cajaError(e));
        } finally {
            archivo.value = '';
        }
    });

    vaciar(cuerpo,
        h('datalist', { id: 'metricas-wolkvox' }, METRICAS_WOLKVOX.map(m => h('option', { value: m }))),
        h('div', { class: 'tarjeta' },
            h('div', { class: 'encabezado-pagina' },
                h('div', {}, h('h2', {}, 'Reglas por estado'),
                    h('p', {}, 'Alerta si el agente lleva más del tiempo límite en ese estado. El nombre se escribe como en Wolkvox (no importan mayúsculas ni tildes).')),
                h('button', { class: 'boton', onclick: () => agregar(estados) }, '+ Agregar estado')),
            tablaEstados,
            zonaVistos),
        h('div', { class: 'tarjeta' },
            h('div', { class: 'encabezado-pagina' },
                h('div', {}, h('h2', {}, 'Reglas por métrica acumulada (opcional)'),
                    h('p', {}, 'Tiempos acumulados del día que entrega Wolkvox, como acw_time.')),
                h('button', { class: 'boton', onclick: () => agregar(metricas, '', 30) }, '+ Agregar métrica')),
            tablaMetricas),
        mensajes,
        h('div', { class: 'tarjeta' },
            h('div', { class: 'botones' },
                guardar, estadoGuardado,
                h('a', { class: 'boton', href: urlDescarga(`/operaciones/${op.id}/reglas/excel`) }, '⬇ Descargar en Excel'),
                h('button', { class: 'boton', onclick: () => archivo.click() }, '⬆ Importar desde Excel'),
                archivo),
            h('p', { class: 'ayuda' }, 'Puedes descargar las reglas, editarlas en Excel y volver a subirlas. Importar reemplaza las reglas actuales.')));
    dibujar();
    redibujarVistos();
}

function tabla(lista, titulo, ejemplo, datalist, redibujar, marcar) {
    if (!lista.length) {
        return h('p', { class: 'ayuda' }, 'No hay reglas. Usa el botón "Agregar".');
    }
    return h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
        h('thead', {}, h('tr', {},
            h('th', { class: 'col-check' }, 'Activa'), h('th', {}, titulo), h('th', { class: 'col-tiempo' }, 'Límite (minutos)'),
            h('th', { class: 'col-equivale' }, 'Equivale a'), h('th', {}, 'Notas'), h('th', { class: 'col-acciones' }, ''))),
        h('tbody', {}, lista.map((regla, i) => {
            const equivale = h('td', { class: 'col-equivale' }, minutosAHora(regla.minutos));
            const fila = h('tr', { class: regla.activa ? '' : 'inactiva' },
                h('td', { class: 'col-check' }, h('input', {
                    type: 'checkbox', checked: regla.activa, 'aria-label': 'Activa',
                    onchange: (e) => { regla.activa = e.target.checked; fila.classList.toggle('inactiva', !regla.activa); marcar(); },
                })),
                h('td', {}, h('input', {
                    type: 'text', value: regla.nombre, placeholder: ejemplo, maxlength: 100, list: datalist, 'aria-label': titulo,
                    oninput: (e) => { regla.nombre = e.target.value; marcar(); },
                })),
                h('td', { class: 'col-tiempo' }, h('input', {
                    type: 'number', value: regla.minutos, min: 0.01, max: 1440, step: 0.5, 'aria-label': 'Límite en minutos',
                    oninput: (e) => { regla.minutos = Number(e.target.value); equivale.textContent = minutosAHora(regla.minutos); marcar(); },
                })),
                equivale,
                h('td', {}, h('input', {
                    type: 'text', value: regla.notas || '', maxlength: 500, 'aria-label': 'Notas',
                    oninput: (e) => { regla.notas = e.target.value; marcar(); },
                })),
                h('td', { class: 'col-acciones' }, h('button', {
                    class: 'boton boton-icono boton-peligro', type: 'button', title: 'Quitar regla', 'aria-label': 'Quitar regla',
                    onclick: () => { lista.splice(i, 1); redibujar(); },
                }, '✕')));
            return fila;
        }))));
}
