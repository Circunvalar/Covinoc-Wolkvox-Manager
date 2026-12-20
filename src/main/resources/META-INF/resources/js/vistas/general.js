// Pestaña General: datos de la operación, datos sensibles, prueba de conexión y borrar.
import { api } from '../api.js';
import { campoVehiculo } from './vehiculo.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, campo, casilla, confirmar, fechaHora, selectorPeriodicidad, selectorDivision } from '../ui.js';

export function vistaGeneral(cuerpo, op, recargarCabecera) {
    const nombre = h('input', { type: 'text', maxlength: 100, value: op.nombre });
    const division = selectorDivision(op.division);
    const vehiculo = campoVehiculo(division, op.vehiculo);
    const servidor = h('input', { type: 'text', maxlength: 20, value: op.servidorWolkvox });
    const token = h('input', { type: 'password', maxlength: 1000, autocomplete: 'new-password',
        placeholder: `Guardado: ${op.tokenOculto}. Escribe uno nuevo solo si quieres cambiarlo.` });
    const webhook = h('input', { type: 'password', maxlength: 2000, autocomplete: 'off',
        placeholder: op.tieneWebhook ? `Guardado (${op.webhookOculto}). Escribe uno nuevo solo para cambiarlo.` : 'https://...logic.azure.com/...' });
    const quitarWebhook = casilla('Quitar el enlace de Teams guardado', null);
    const periodicidad = selectorPeriodicidad(op.periodicidadMinutos);
    const enviarTeams = casilla('Enviar alertas a Teams', 'Se etiqueta solo a los coordinadores de la planta activa.', { checked: op.enviarTeams });
    const incluirTodos = casilla('Incluir en el Excel una hoja con todos los agentes conectados', null, { checked: op.incluirTodosLosAgentes });
    const mensajes = h('div');
    const resultadoPrueba = h('div');

    const probar = h('button', { type: 'button', class: 'boton' }, 'Probar conexión con Wolkvox');
    probar.addEventListener('click', async () => {
        probar.disabled = true;
        vaciar(resultadoPrueba, h('p', { class: 'ayuda' }, 'Consultando Wolkvox…'));
        try {
            const r = await api.post(`/operaciones/${op.id}/probar-conexion`, { servidorWolkvox: servidor.value, token: token.value });
            vaciar(resultadoPrueba, cajaMensaje(r.ok ? 'exito' : 'error', r.mensaje,
                r.estados?.length ? ['Estados que llegaron: ' + r.estados.join(', ')] : []));
        } catch (e) {
            vaciar(resultadoPrueba, cajaError(e));
        } finally {
            probar.disabled = false;
        }
    });

    const guardar = h('button', { type: 'submit', class: 'boton boton-primario' }, 'Guardar cambios');
    const formulario = h('form', { class: 'formulario', novalidate: true },
        h('h2', {}, 'Datos de la operación'),
        !op.division ? h('div', { class: 'mensaje mensaje-aviso' }, 'Esta campaña no tiene división. Elígela para saber de qué base sale su planta activa.') : null,
        h('div', { class: 'fila-campos' },
            campo('División', division, 'De esta división se toma la planta activa: ASSET, ACTIVITY o SEP.'),
            vehiculo.el),
        h('div', { class: 'fila-campos' },
            campo('Nombre', nombre),
            campo('Reporte automático', periodicidad, 'En horas fijas: con 15 minutos, a las :00, :15, :30 y :45.')),
        h('h2', {}, 'Wolkvox'),
        h('div', { class: 'fila-campos' },
            campo('Servidor de Wolkvox', servidor, 'El número de https://wv{servidor}.wolkvox.com'),
            campo('Token de la API', token, 'Se guarda cifrado y nunca se vuelve a mostrar completo.')),
        h('div', { class: 'botones' }, probar),
        resultadoPrueba,
        h('h2', {}, 'Teams'),
        campo('Enlace de Teams (webhook)', webhook, 'En el canal: … > Workflows > "Post to a channel when a webhook request is received".'),
        op.tieneWebhook ? quitarWebhook.el : null,
        enviarTeams.el,
        h('p', { class: 'ayuda' }, 'Solo se etiqueta a los coordinadores de las personas que están en la planta activa. Sus correos se ponen en Configuración > Coordinadores.'),
        h('h2', {}, 'Excel del reporte'),
        incluirTodos.el,
        mensajes,
        h('div', { class: 'botones' }, guardar,
            op.actualizadaPor ? h('span', { class: 'ayuda' }, `Último cambio: ${fechaHora(op.actualizadaEn)} por ${op.actualizadaPor}`) : null));

    formulario.addEventListener('submit', async (e) => {
        e.preventDefault();
        guardar.disabled = true;
        vaciar(mensajes);
        try {
            const actualizada = await api.put(`/operaciones/${op.id}`, {
                nombre: nombre.value,
                division: division.value,
                vehiculo: vehiculo.valor(),
                servidorWolkvox: servidor.value,
                token: token.value,
                webhookTeams: webhook.value,
                quitarWebhook: quitarWebhook.input.checked,
                periodicidadMinutos: Number(periodicidad.value),
                activa: op.activa,
                enviarTeams: enviarTeams.input.checked,
                incluirTodosLosAgentes: incluirTodos.input.checked,
                coordinadorDefectoNombre: op.coordinadorDefectoNombre,
                coordinadorDefectoCorreo: op.coordinadorDefectoCorreo,
                version: op.version,
            });
            aviso('Cambios guardados.', 'exito');
            Object.assign(op, actualizada);
            token.value = '';
            webhook.value = '';
            await recargarCabecera();
            vistaGeneral(cuerpo, op, recargarCabecera);
        } catch (err) {
            vaciar(mensajes, cajaError(err));
            guardar.disabled = false;
        }
    });

    const borrar = h('button', { class: 'boton boton-peligro' }, 'Eliminar operación');
    borrar.addEventListener('click', async () => {
        const ok = await confirmar('Eliminar operación',
            'Se borran sus reglas, su planta activa, su tarjeta y todo su historial de reportes. No se puede deshacer.',
            { textoBoton: 'Eliminar', peligro: true, escribir: op.nombre });
        if (!ok) return;
        try {
            await api.eliminar(`/operaciones/${op.id}`);
            aviso('Operación eliminada.', 'exito');
            location.hash = '#/';
        } catch (e) {
            aviso(e.message, 'error');
        }
    });

    vaciar(cuerpo,
        h('div', { class: 'tarjeta' }, formulario),
        h('div', { class: 'tarjeta' }, h('h2', {}, 'Zona de peligro'),
            h('p', { class: 'ayuda' }, 'Eliminar la operación borra todos sus datos.'), borrar));
}
