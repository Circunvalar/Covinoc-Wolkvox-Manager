// Página de una operación: encabezado, pasos pendientes y pestañas.
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, fechaHora, hora, insigniaEstado } from '../ui.js';
import { vistaGeneral } from './general.js';
import { vistaReglas } from './reglas.js';
import { vistaPlanta } from './planta.js';
import { vistaSkills } from './skills.js';
import { vistaPerfiles } from './perfiles.js';
import { vistaTarjeta } from './tarjeta.js';
import { vistaReportes } from './reportes.js';
import { vistaExportes } from './exportes.js';

const PESTANAS = [
    ['general', 'General', vistaGeneral],
    ['exportes', 'Campañas y exportes', vistaExportes],
    ['planta', 'Planta activa', vistaPlanta],
    ['skills', 'Skills', vistaSkills],
    ['reglas', 'Reglas (alertas)', vistaReglas],
    ['perfiles', 'Perfiles', vistaPerfiles],
    ['tarjeta', 'Tarjeta de Teams', vistaTarjeta],
    ['reportes', 'Reportes', vistaReportes],
];

export async function vistaOperacion(contenido, id, pestana) {
    let op;
    try {
        op = await api.get(`/operaciones/${id}`);
    } catch (e) {
        vaciar(contenido, cajaError(e), h('a', { href: '#/' }, '← Volver a las operaciones'));
        return;
    }
    const actual = PESTANAS.find(p => p[0] === pestana) || PESTANAS[0];
    const cuerpo = h('div');
    const cabecera = h('div');

    const recargarCabecera = async () => {
        try {
            op = await api.get(`/operaciones/${id}`);
            vaciar(cabecera, encabezado(op, recargarCabecera));
        } catch (e) { /* se mantiene la anterior */ }
    };
    vaciar(cabecera, encabezado(op, recargarCabecera));

    vaciar(contenido,
        h('p', {}, h('a', { href: '#/' }, '← Operaciones')),
        cabecera,
        h('nav', { class: 'pestanas', 'aria-label': 'Secciones de la operación' },
            PESTANAS.map(([clave, titulo]) => h('a', {
                href: `#/operacion/${id}/${clave}`,
                class: clave === actual[0] ? 'activa' : '',
                'aria-current': clave === actual[0] ? 'page' : null,
            }, titulo))),
        cuerpo);

    return actual[2](cuerpo, op, recargarCabecera);
}

function encabezado(op, recargar) {
    const activar = h('button', { class: `boton ${op.activa ? '' : 'boton-primario'}` },
        op.activa ? '⏸ Desactivar' : '▶ Activar reportes automáticos');
    activar.addEventListener('click', async () => {
        activar.disabled = true;
        try {
            await api.put(`/operaciones/${op.id}/activa`, { activa: !op.activa });
            aviso(op.activa ? 'Reportes automáticos desactivados.' : 'Reportes automáticos activados.', 'exito');
            await recargar();
        } catch (e) {
            aviso(e.message, 'error');
            activar.disabled = false;
        }
    });

    const pasos = [
        ['Token de Wolkvox', true, 'general'],
        ['Planta activa cargada', op.agentesPlanta > 0 || op.plantaOrigen === 'BASE_DATOS', 'planta'],
        ['Skills seleccionadas', op.skillsSeleccionadas?.length > 0, 'skills'],
        ['Reglas activas', op.reglasActivas > 0, 'reglas'],
        ['Enlace de Teams', !op.enviarTeams || op.tieneWebhook, 'general'],
        ['Reportes automáticos activos', op.activa, null],
    ];
    const completa = pasos.every(p => p[1]);
    const ultimo = op.ultimoReporte;

    return h('div', {},
        h('div', { class: 'encabezado-pagina' },
            h('div', {},
                h('h1', {}, op.nombre, ' ', op.division ? h('span', { class: 'insignia insignia-division' }, op.division) : null, ' ', op.activa
                    ? h('span', { class: 'insignia insignia-activa' }, '● Activa')
                    : h('span', { class: 'insignia' }, 'Inactiva')),
                h('p', {}, op.activa
                    ? `Reporte automático cada ${op.periodicidadMinutos} min · próximo a las ${hora(op.proximoReporte)}`
                    : 'Los reportes automáticos están apagados.',
                    ultimo ? [' · Último: ', insigniaEstado(ultimo.estado), ` ${fechaHora(ultimo.inicio)}`] : null),
                h('p', { class: 'resumen-filtro' },
                    'Skills: ', op.skillsSeleccionadas?.length
                        ? op.skillsSeleccionadas.map(s => h('span', { class: 'chip chip-skill' }, s))
                        : h('a', { href: `#/operacion/${op.id}/skills` }, 'todas (sin filtro)'),
                    ' · Perfil: ', op.perfilActivo ? h('strong', {}, op.perfilActivo) : h('a', { href: `#/operacion/${op.id}/perfiles` }, 'ninguno'))),
            h('div', { class: 'botones' }, activar)),
        completa ? null : h('div', { class: 'tarjeta' },
            h('h3', {}, 'Para dejar lista esta operación'),
            h('ol', { class: 'pasos' }, pasos.map(([texto, hecho, pestana]) => h('li', { class: hecho ? 'hecho' : '' },
                h('span', { class: 'marca-paso' }, hecho ? '✓' : '○'),
                pestana && !hecho ? h('a', { href: `#/operacion/${op.id}/${pestana}` }, texto) : texto)))));
}
