// Pestaña Perfiles: 3 configuraciones guardadas por operación para cambiar rápido entre ellas.
// Un perfil guarda las reglas, las skills que se reportan y si se envía a Teams.
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, confirmar, fechaHora } from '../ui.js';

export async function vistaPerfiles(cuerpo, op, recargarCabecera) {
    let datos;
    try {
        datos = await api.get(`/operaciones/${op.id}/perfiles`);
    } catch (e) {
        vaciar(cuerpo, cajaError(e));
        return;
    }
    const actualizar = async (nuevos) => {
        datos = nuevos;
        await recargarCabecera();
        pintar();
    };
    const lista = h('div', { class: 'grilla' });
    const pintar = () => vaciar(lista, datos.perfiles.map(p => tarjetaPerfil(op, p, actualizar)));
    pintar();

    vaciar(cuerpo,
        h('div', { class: 'tarjeta' },
            h('h2', {}, 'Perfiles de alertas'),
            h('p', { class: 'ayuda' }, 'Cada operación tiene 3 perfiles. Un perfil guarda las reglas de tiempo, las skills que se ',
                'reportan y si se envía a Teams. Al aplicarlo, esa configuración reemplaza la actual. ',
                'Si después cambias las reglas o las skills a mano, el perfil deja de estar activo hasta que lo vuelvas a guardar o aplicar.')),
        lista);
}

function tarjetaPerfil(op, p, actualizar) {
    const nombre = h('input', { type: 'text', maxlength: 60, value: p.nombre, 'aria-label': `Nombre del perfil ${p.numero}` });
    const renombrar = h('button', { class: 'boton boton-chico' }, 'Renombrar');
    const guardar = h('button', { class: 'boton' }, p.configurado ? '💾 Reemplazar con la configuración actual' : '💾 Guardar la configuración actual');
    const aplicar = h('button', { class: 'boton boton-primario', disabled: !p.configurado || p.activo }, p.activo ? '✓ Aplicado' : '▶ Aplicar');

    const accion = async (boton, fn, exito) => {
        boton.disabled = true;
        try {
            await actualizar(await fn());
            aviso(exito, 'exito');
        } catch (e) {
            aviso(e.message, 'error');
            boton.disabled = false;
        }
    };
    renombrar.addEventListener('click', () => accion(renombrar,
        () => api.put(`/operaciones/${op.id}/perfiles/${p.numero}/nombre`, { nombre: nombre.value }), 'Perfil renombrado.'));
    guardar.addEventListener('click', async () => {
        if (p.configurado && !await confirmar('Reemplazar perfil',
            `Se guardarán en "${nombre.value}" las reglas, skills y envío a Teams que tiene ahora la operación.`, { textoBoton: 'Reemplazar' })) return;
        accion(guardar, () => api.put(`/operaciones/${op.id}/perfiles/${p.numero}`, { nombre: nombre.value }), 'Configuración guardada en el perfil.');
    });
    aplicar.addEventListener('click', async () => {
        if (!await confirmar('Aplicar perfil',
            `Las reglas, las skills y el envío a Teams de la operación se reemplazarán por los del perfil "${p.nombre}".`, { textoBoton: 'Aplicar' })) return;
        accion(aplicar, () => api.post(`/operaciones/${op.id}/perfiles/${p.numero}/aplicar`), `Perfil "${p.nombre}" aplicado.`);
    });

    return h('div', { class: `tarjeta perfil ${p.activo ? 'perfil-activo' : ''}` },
        h('h3', {}, `Perfil ${p.numero} `, p.activo ? h('span', { class: 'insignia insignia-activa' }, '● Activo') : null),
        h('div', { class: 'botones' }, nombre, renombrar),
        p.configurado
            ? h('dl', { class: 'op-datos' },
                h('dt', {}, 'Reglas'), h('dd', {}, `${p.reglasActivas} activas (${p.reglasEstados} de estado, ${p.reglasMetricas} de métrica)`),
                h('dt', {}, 'Skills'), h('dd', {}, p.skills.length ? p.skills.join(', ') : 'Todas (sin filtro)'),
                h('dt', {}, 'Teams'), h('dd', {}, p.enviarTeams ? 'Se envía' : 'No se envía'),
                h('dt', {}, 'Guardado'), h('dd', {}, `${fechaHora(p.actualizadoEn)}${p.actualizadoPor ? ' · ' + p.actualizadoPor : ''}`))
            : h('p', { class: 'ayuda' }, 'Vacío. Configura las reglas y las skills como las quieras y guárdalas aquí.'),
        h('div', { class: 'botones' }, aplicar, guardar));
}
