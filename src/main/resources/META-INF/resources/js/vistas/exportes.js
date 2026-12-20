// Pestaña Campañas y exportes: campañas registradas de la operación (agregar desde la lista de
// Wolkvox o por ID, quitar) y exportes en Excel con el nombre estándar <ID>-<tipo>-<nombre>-<ddMMaaaa>.
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, confirmar, hora } from '../ui.js';

const RESULTADOS = {
    COMPLETO: ['Exportado', 'insignia-exito'],
    INCOMPLETO: ['Posiblemente incompleto', 'insignia-aviso'],
    ERROR: ['Falló', 'insignia-error'],
};

export async function vistaExportes(cuerpo, op) {
    const lista = h('div');
    const resultado = h('div');
    const agregar = h('div');
    const ocupados = new Set();

    const cargar = async () => {
        try {
            const campanas = await api.get(`/operaciones/${op.id}/campanas`);
            vaciar(lista, tablaCampanas(campanas));
        } catch (e) {
            vaciar(lista, cajaError(e));
        }
    };

    const exportarUna = async (c, boton) => {
        if (ocupados.has(c.id)) return;
        ocupados.add(c.id);
        boton.disabled = true;
        boton.textContent = 'Exportando…';
        try {
            const r = await api.descargar(`/operaciones/${op.id}/campanas/${c.id}/exporte`);
            const registros = r.cabeceras.get('X-Exporte-Registros');
            const total = r.cabeceras.get('X-Exporte-Total');
            if (r.cabeceras.get('X-Exporte-Incompleto') === 'true') {
                vaciar(resultado, cajaMensaje('aviso', `El exporte de ${c.campaignId} puede estar incompleto`, [
                    `Wolkvox informó ${total || 'un total desconocido'} registros y llegaron ${registros}.`,
                    'Wolkvox entrega máximo 60.000 registros por descarga. Revisa el archivo antes de entregarlo a Analítica.',
                    `Archivo descargado: ${r.nombre}`]));
                aviso(`Exporte descargado con aviso: ${r.nombre}`, 'error');
            } else {
                vaciar(resultado);
                aviso(`Descargado: ${r.nombre} (${registros} registros)`, 'exito');
            }
        } catch (e) {
            vaciar(resultado, cajaError(e));
        } finally {
            ocupados.delete(c.id);
            await cargar();
        }
    };

    const tablaCampanas = (campanas) => {
        if (!campanas.length) {
            return h('div', { class: 'vacio' },
                h('h2', {}, 'Aún no hay campañas en esta operación'),
                h('p', {}, 'Agrégalas desde la lista de Wolkvox o escribiendo su ID.'));
        }
        const pendientes = campanas.filter(c => !c.exporteHoy || c.exporteHoy.resultado === 'ERROR').length;
        return h('div', {},
            h('p', { class: 'resumen-filtro' }, pendientes
                ? `${campanas.length - pendientes} de ${campanas.length} campañas exportadas hoy · ${pendientes} pendiente(s).`
                : `Las ${campanas.length} campañas ya se exportaron hoy.`),
            h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
                h('thead', {}, h('tr', {}, ['ID', 'Campaña', 'Tipo', 'Exporte de hoy', ''].map(t => h('th', {}, t)))),
                h('tbody', {}, campanas.map(c => {
                    const exportar = h('button', { class: 'boton boton-primario boton-chico' }, '⬇ Exportar');
                    exportar.addEventListener('click', () => exportarUna(c, exportar));
                    const quitar = h('button', { class: 'boton boton-chico boton-peligro', title: 'Quitar de la operación' }, 'Quitar');
                    quitar.addEventListener('click', async () => {
                        const ok = await confirmar('Quitar campaña',
                            `¿Quitar ${c.campaignId} · ${c.nombre} de esta operación? En Wolkvox no cambia nada.`, { textoBoton: 'Quitar', peligro: true });
                        if (!ok) return;
                        try {
                            await api.eliminar(`/operaciones/${op.id}/campanas/${c.id}`);
                            aviso('Campaña quitada.', 'exito');
                            await cargar();
                            await mostrarAgregar();
                        } catch (e) { aviso(e.message, 'error'); }
                    });
                    return h('tr', {},
                        h('td', {}, h('strong', {}, c.campaignId)),
                        h('td', {}, c.nombre, c.skillId ? h('div', { class: 'detalle' }, `Skill ${c.skillId}`) : null),
                        h('td', {}, h('span', { class: 'insignia' }, c.tipo)),
                        h('td', {}, estadoExporte(c.exporteHoy)),
                        h('td', {}, h('div', { class: 'botones derecha' }, exportar, quitar)));
                })))));
    };

    const exportarTodas = h('button', { class: 'boton boton-primario' }, '⬇ Exportar todas (.zip)');
    exportarTodas.addEventListener('click', async () => {
        exportarTodas.disabled = true;
        exportarTodas.textContent = 'Exportando todas… (una por una, puede tardar)';
        try {
            const r = await api.descargar(`/operaciones/${op.id}/exportes/todas`);
            const resumen = JSON.parse(decodeURIComponent(r.cabeceras.get('X-Exporte-Resumen') || '%5B%5D'));
            vaciar(resultado, resumenTodas(r.nombre, resumen));
            aviso(`Descargado: ${r.nombre}`, 'exito');
        } catch (e) {
            vaciar(resultado, cajaError(e));
        } finally {
            exportarTodas.disabled = false;
            exportarTodas.textContent = '⬇ Exportar todas (.zip)';
            await cargar();
        }
    });

    const mostrarAgregar = async () => {
        const idCampana = h('input', { type: 'text', inputmode: 'numeric', placeholder: 'Ej. 1021', 'aria-label': 'ID de la campaña', class: 'campo-id' });
        const consultar = h('button', { class: 'boton' }, 'Buscar ID');
        const vistaPrevia = h('div');
        const deLista = h('div', {}, h('p', { class: 'detalle' }, 'Consultando la lista de campañas en Wolkvox…'));

        const guardar = async (campaignId) => {
            try {
                const c = await api.post(`/operaciones/${op.id}/campanas`, { campaignId });
                aviso(`Campaña ${c.campaignId} · ${c.nombre} agregada.`, 'exito');
                await cargar();
                await mostrarAgregar();
            } catch (e) { aviso(e.message, 'error'); }
        };

        consultar.addEventListener('click', async () => {
            const id = idCampana.value.trim();
            if (!id) return;
            consultar.disabled = true;
            try {
                const c = await api.get(`/operaciones/${op.id}/campanas/wolkvox/${encodeURIComponent(id)}`);
                const boton = h('button', { class: 'boton boton-primario boton-chico' }, 'Agregar');
                boton.addEventListener('click', () => guardar(c.campaignId));
                vaciar(vistaPrevia, h('div', { class: 'mensaje mensaje-info' },
                    h('strong', {}, `${c.campaignId} · ${c.nombre}`), ` · ${c.tipoWolkvox || 'tipo desconocido'} · estado ${c.estado || '—'} `, boton));
            } catch (e) {
                vaciar(vistaPrevia, cajaError(e));
            } finally {
                consultar.disabled = false;
            }
        });
        idCampana.addEventListener('keydown', (e) => { if (e.key === 'Enter') consultar.click(); });

        vaciar(agregar, h('div', { class: 'tarjeta' },
            h('h3', {}, 'Agregar campañas'),
            h('div', { class: 'botones' }, idCampana, consultar), vistaPrevia,
            h('h4', {}, 'O elige de las campañas que Wolkvox tiene para esta operación'), deLista));

        try {
            const disponibles = await api.get(`/operaciones/${op.id}/campanas/wolkvox`);
            vaciar(deLista, disponibles.length
                ? h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
                    h('thead', {}, h('tr', {}, ['ID', 'Campaña', 'Tipo', 'Estado', 'Registros', ''].map(t => h('th', {}, t)))),
                    h('tbody', {}, disponibles.map(c => {
                        const boton = h('button', { class: 'boton boton-chico' }, '+ Agregar');
                        boton.addEventListener('click', () => { boton.disabled = true; guardar(c.campaignId); });
                        return h('tr', {}, h('td', {}, c.campaignId), h('td', {}, c.nombre), h('td', {}, c.tipoWolkvox),
                            h('td', {}, c.estado), h('td', {}, c.registros), h('td', {}, boton));
                    }))))
                : h('p', { class: 'detalle' }, 'Todas las campañas que muestra Wolkvox ya están registradas.'));
        } catch (e) {
            vaciar(deLista, cajaError(e), h('p', { class: 'detalle' }, 'Puedes seguir agregando campañas por ID.'));
        }
    };

    vaciar(cuerpo,
        h('div', { class: 'tarjeta' },
            h('div', { class: 'encabezado-pagina' },
                h('div', {},
                    h('h2', {}, 'Exportes de campañas'),
                    h('p', { class: 'detalle' }, 'El archivo llega en Excel con el nombre <ID campaña>-<tipo>-<nombre>-<ddMMaaaa>.xlsx ',
                        'y se descarga solo en este equipo.')),
                h('div', { class: 'botones' }, exportarTodas)),
            resultado, lista),
        agregar);
    await cargar();
    mostrarAgregar();
}

function estadoExporte(e) {
    if (!e) return h('span', { class: 'insignia' }, 'Pendiente');
    const [texto, clase] = RESULTADOS[e.resultado] || [e.resultado, ''];
    return h('div', {},
        h('span', { class: `insignia ${clase}` }, texto),
        h('div', { class: 'detalle' }, `${hora(e.fechaHora)} · ${e.usuario}`,
            e.registros !== null && e.registros !== undefined ? ` · ${e.registros} registros` : ''),
        e.mensaje ? h('div', { class: 'detalle' }, e.mensaje) : null);
}

function resumenTodas(nombre, resumen) {
    const fallas = resumen.filter(r => r.resultado === 'ERROR');
    const incompletos = resumen.filter(r => r.resultado === 'INCOMPLETO');
    const tipo = fallas.length ? 'error' : incompletos.length ? 'aviso' : 'exito';
    return cajaMensaje(tipo, `${nombre}: ${resumen.length - fallas.length} de ${resumen.length} campañas exportadas`,
        resumen.map(r => `${r.campaignId} · ${r.nombreCampana}: ` + (r.resultado === 'ERROR'
            ? `falló — ${r.mensaje}`
            : `${r.registros} registros${r.resultado === 'INCOMPLETO' ? ` (Wolkvox informó ${r.totalWolkvox ?? 'un total desconocido'}: revísalo)` : ''}`)));
}
