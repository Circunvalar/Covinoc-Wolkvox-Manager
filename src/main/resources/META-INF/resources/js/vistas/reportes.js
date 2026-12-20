// Pestaña Reportes: generar uno manual, ver el acumulado del día (por skill) y el historial.
import { api, urlDescarga } from '../api.js';
import { h, vaciar, aviso, cajaError, claseResultado, fechaHora, insigniaEstado } from '../ui.js';

/** Tarjeta con el resultado de un reporte (también se usa en la lista de operaciones). */
export function mostrarResultado(r) {
    return h('div', { class: `tarjeta resultado ${claseResultado(r.estado)}` },
        h('h3', {}, `${r.operacion} · reporte ${r.origen === 'MANUAL' ? 'manual' : 'automático'} `, insigniaEstado(r.estado)),
        h('p', { class: 'subtitulo' }, `${fechaHora(r.inicio)} · ${(r.duracionMs / 1000).toFixed(1)} s`),
        r.estado === 'ERROR' || r.estado === 'OMITIDO'
            ? h('div', { class: 'mensaje mensaje-error' }, r.motivoError)
            : h('p', {}, `Agentes consultados: ${r.agentes} · Alertas: ${r.alertas}`,
                r.alertas === 0 ? ' · Ningún agente excede los tiempos.' : '',
                r.notificaciones?.length ? ` · Enviado por: ${r.notificaciones.join(', ')}` : ''),
        r.problemas?.length ? h('div', { class: 'mensaje mensaje-error' }, h('strong', {}, 'Fallas:'),
            h('ul', {}, r.problemas.map(p => h('li', {}, p)))) : null,
        r.advertencias?.length ? h('div', { class: 'mensaje mensaje-aviso' }, h('strong', {}, 'Avisos:'),
            h('ul', {}, r.advertencias.map(a => h('li', {}, a)))) : null,
        r.reporteId && r.excelNombre ? h('a', { class: 'boton boton-chico', href: urlDescarga(`/reportes/${r.reporteId}/excel`) }, '⬇ Descargar Excel del día') : null);
}

export async function vistaReportes(cuerpo, op, recargarCabecera) {
    const resultado = h('div');
    const historial = h('div');
    const dia = h('div');
    const fecha = h('input', { type: 'date', 'aria-label': 'Día del acumulado' });

    const cargarDia = async () => {
        try {
            const resumen = await api.get(`/operaciones/${op.id}/reportes/dia${fecha.value ? '?fecha=' + fecha.value : ''}`);
            if (!fecha.value) fecha.value = resumen.fecha;
            vaciar(dia, acumuladoDia(op, resumen));
        } catch (e) {
            vaciar(dia, cajaError(e));
        }
    };
    fecha.addEventListener('change', cargarDia);

    const cargarHistorial = async () => {
        try {
            const lista = await api.get(`/operaciones/${op.id}/reportes?limite=100`);
            vaciar(historial, tablaHistorial(lista));
        } catch (e) {
            vaciar(historial, cajaError(e));
        }
    };

    const generar = h('button', { class: 'boton boton-primario' }, '▶ Generar reporte ahora');
    generar.addEventListener('click', async () => {
        generar.disabled = true;
        generar.textContent = 'Generando… (consulta a Wolkvox)';
        try {
            const r = await api.post(`/operaciones/${op.id}/reportes`);
            vaciar(resultado, mostrarResultado(r));
            await cargarHistorial();
            await cargarDia();
            await recargarCabecera();
        } catch (e) {
            aviso(e.message, 'error');
        } finally {
            generar.disabled = false;
            generar.textContent = '▶ Generar reporte ahora';
        }
    });

    vaciar(cuerpo,
        h('div', { class: 'tarjeta' },
            h('h2', {}, 'Reporte manual'),
            h('p', { class: 'ayuda' }, 'Consulta Wolkvox ahora, genera el Excel y envía la alerta. No cambia la hora de los reportes automáticos.'),
            generar),
        resultado,
        h('div', { class: 'tarjeta' },
            h('div', { class: 'encabezado-pagina' }, h('h2', {}, 'Alertas del día (acumulado)'), fecha),
            h('p', { class: 'ayuda' }, 'Cada reporte suma sus alertas a las anteriores: aquí y en el Excel se ven todas las alertas del día.'),
            dia),
        h('div', { class: 'tarjeta' }, h('h2', {}, 'Historial'), historial));
    await Promise.all([cargarHistorial(), cargarDia()]);

    const intervalo = setInterval(() => {
        if (document.body.contains(historial)) {
            cargarHistorial();
            cargarDia();
        }
    }, 30000);
    return () => clearInterval(intervalo);
}

function tablaHistorial(lista) {
    if (!lista.length) {
        return h('p', { class: 'ayuda' }, 'Todavía no hay reportes de esta operación.');
    }
    return h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
        h('thead', {}, h('tr', {}, h('th', {}, 'Fecha'), h('th', {}, 'Tipo'), h('th', {}, 'Resultado'), h('th', {}, 'Agentes'),
            h('th', {}, 'Alertas'), h('th', {}, 'Enviado'), h('th', {}, 'Detalle'), h('th', {}, 'Excel'))),
        h('tbody', {}, lista.map(r => {
            const detalles = [...(r.motivoError ? [r.motivoError] : []), ...(r.problemas || []), ...(r.advertencias || [])];
            return h('tr', {},
                h('td', {}, fechaHora(r.inicio)),
                h('td', {}, r.origen === 'MANUAL' ? 'Manual' : 'Automático',
                    r.origen === 'MANUAL' && r.solicitadoPor ? h('div', { class: 'detalle' }, r.solicitadoPor) : null),
                h('td', {}, insigniaEstado(r.estado)),
                h('td', {}, String(r.agentes)),
                h('td', {}, String(r.alertas)),
                h('td', {}, r.notificaciones?.length ? r.notificaciones.join(', ') : '—'),
                h('td', { class: 'detalle' }, detalles.length
                    ? h('details', {}, h('summary', {}, `${detalles.length} mensaje(s)`), h('ul', { class: 'lista-simple' }, detalles.map(d => h('li', {}, d))))
                    : '—'),
                h('td', {}, r.excelNombre ? h('a', { href: urlDescarga(`/reportes/${r.reporteId}/excel`) }, '⬇ Excel') : '—'));
        }))));
}

function acumuladoDia(op, r) {
    if (!r.alertas) {
        return h('p', { class: 'ayuda' }, 'Ese día no hay alertas registradas.');
    }
    return h('div', {},
        h('dl', { class: 'op-datos' },
            h('dt', {}, 'Alertas'), h('dd', {}, h('strong', {}, String(r.alertas))),
            h('dt', {}, 'Agentes'), h('dd', {}, String(r.agentes)),
            h('dt', {}, 'Cortes'), h('dd', {}, String(r.cortes))),
        h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
            h('thead', {}, h('tr', {}, h('th', {}, 'Skill'), h('th', {}, 'Alertas'), h('th', {}, 'Agentes'))),
            h('tbody', {}, r.porSkill.map(s => h('tr', {}, h('td', {}, h('strong', {}, s.skill)),
                h('td', {}, String(s.alertas)), h('td', {}, String(s.agentes))))))),
        h('div', { class: 'botones' },
            h('a', { class: 'boton boton-chico', href: urlDescarga(`/operaciones/${op.id}/reportes/dia/excel?fecha=${r.fecha}`) },
                '⬇ Excel con todas las alertas del día')));
}
