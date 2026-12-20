// Lista de operaciones y formulario para crear una nueva.
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, campo, casilla, fechaHora, hora, insigniaEstado, selectorPeriodicidad, selectorDivision, DIVISIONES } from '../ui.js';
import { mostrarResultado } from './reportes.js';
import { campoVehiculo } from './vehiculo.js';

export async function vistaOperaciones(contenido) {
    let operaciones;
    try {
        operaciones = await api.get('/operaciones');
    } catch (e) {
        vaciar(contenido, cajaError(e));
        return;
    }

    const encabezado = h('div', { class: 'encabezado-pagina' },
        h('div', {}, h('h1', {}, 'Operaciones'),
            h('p', {}, 'Cada operación (campaña) tiene su propio token de Wolkvox, su planta activa, sus skills, sus reglas, sus perfiles y su canal de Teams.')),
        h('a', { class: 'boton boton-primario', href: '#/nueva' }, '+ Nueva operación'));

    if (!operaciones.length) {
        vaciar(contenido, encabezado, h('div', { class: 'tarjeta vacio' },
            h('h2', {}, 'Todavía no hay operaciones'),
            h('p', {}, 'Crea la primera con el servidor y el token de Wolkvox de tu operación.'),
            h('a', { class: 'boton boton-primario', href: '#/nueva' }, 'Crear la primera operación')));
        return;
    }

    const resultado = h('div');
    const grupos = h('div');
    vaciar(grupos, gruposPorDivision(operaciones, resultado));
    vaciar(contenido, encabezado, resultado, grupos);

    // Se actualiza sola cada 30 s para ver los reportes automáticos
    const intervalo = setInterval(async () => {
        if (!document.body.contains(resultado)) return;
        try {
            const nuevas = await api.get('/operaciones');
            vaciar(grupos, gruposPorDivision(nuevas, resultado));
        } catch (e) { /* se intentará de nuevo */ }
    }, 30000);
    return () => clearInterval(intervalo);
}

/** Cuadrícula de campañas agrupada por división (ASSET, ACTIVITY, SEP y las que aún no tienen). */
function gruposPorDivision(operaciones, resultado) {
    const orden = [...DIVISIONES.map(([v]) => v), null];
    return orden.map(division => {
        const lista = operaciones.filter(op => (op.division || null) === division);
        if (!lista.length) return null;
        return h('section', {},
            h('div', { class: 'division-titulo' },
                h('h2', {}, division || 'Sin división'),
                h('span', {}, division ? `${lista.length} campaña(s)` : 'Elige su división en la pestaña General')),
            h('div', { class: 'grilla' }, lista.map(op => tarjetaOperacion(op, resultado))));
    });
}

function tarjetaOperacion(op, resultado) {
    const pendientes = [];
    if (!op.agentesPlanta && op.plantaOrigen !== 'BASE_DATOS') pendientes.push('Planta activa: sin archivo cargado');
    if (!op.skillsSeleccionadas?.length) pendientes.push('Sin skills seleccionadas (se reporta todo)');
    if (op.enviarTeams && !op.tieneWebhook) pendientes.push('Sin enlace de Teams');
    if (!op.reglasActivas) pendientes.push('Sin reglas activas');
    if (!op.division) pendientes.push('Sin división');
    else if (!op.vehiculo) pendientes.push('Sin vehículo');

    const boton = h('button', { class: 'boton boton-chico' }, '▶ Generar reporte ahora');
    boton.addEventListener('click', async () => {
        boton.disabled = true;
        boton.textContent = 'Generando…';
        try {
            const r = await api.post(`/operaciones/${op.id}/reportes`);
            vaciar(resultado, mostrarResultado(r));
            resultado.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
        } catch (e) {
            aviso(e.message, 'error');
        } finally {
            boton.disabled = false;
            boton.textContent = '▶ Generar reporte ahora';
        }
    });

    const ultimo = op.ultimoReporte;
    return h('article', { class: 'tarjeta op-tarjeta' },
        h('div', { class: 'op-tarjeta-cabeza' },
            h('h2', {}, h('a', { href: `#/operacion/${op.id}` }, op.nombre)),
            op.activa ? h('span', { class: 'insignia insignia-activa' }, '● Activa') : h('span', { class: 'insignia' }, 'Inactiva')),
        h('dl', { class: 'op-datos' },
            h('dt', {}, 'División'), h('dd', {}, op.division ? `${op.division}${op.vehiculo ? ' · ' + op.vehiculo : ''}` : '—'),
            h('dt', {}, 'Automático'), h('dd', {}, op.activa
                ? `cada ${op.periodicidadMinutos} min · próximo ${hora(op.proximoReporte)}`
                : 'apagado'),
            h('dt', {}, 'Último'), h('dd', {}, ultimo
                ? [insigniaEstado(ultimo.estado), ` ${fechaHora(ultimo.inicio)} · ${ultimo.alertas} alerta(s)`]
                : 'sin reportes todavía'),
            h('dt', {}, 'Reglas'), h('dd', {}, `${op.reglasActivas} activa(s)`),
            h('dt', {}, 'Skills'), h('dd', {}, op.skillsSeleccionadas?.length ? op.skillsSeleccionadas.join(', ') : 'todas'),
            h('dt', {}, 'Perfil'), h('dd', {}, op.perfilActivo || '—'),
            h('dt', {}, 'Planta activa'), h('dd', {}, op.plantaOrigen === 'BASE_DATOS' ? 'base de datos'
                : op.agentesPlanta ? `${op.agentesPlanta} agente(s)` : '—')),
        ultimo?.estado === 'ERROR' && ultimo.motivoError ? h('div', { class: 'mensaje mensaje-error' }, ultimo.motivoError) : null,
        pendientes.length ? h('div', { class: 'mensaje mensaje-aviso' }, pendientes.join(' · ')) : null,
        h('div', { class: 'botones' },
            h('a', { class: 'boton boton-chico boton-primario', href: `#/operacion/${op.id}` }, 'Abrir'),
            boton));
}

// =====================================================================
// Nueva operación
// =====================================================================

export async function vistaNuevaOperacion(contenido) {
    const division = selectorDivision();
    const vehiculo = campoVehiculo(division);
    const nombre = h('input', { type: 'text', maxlength: 100, required: true, placeholder: 'Ej. Servicio al cliente', autocomplete: 'off' });
    const servidor = h('input', { type: 'text', maxlength: 20, required: true, placeholder: 'Ej. 0042', autocomplete: 'off' });
    const token = h('input', { type: 'password', maxlength: 1000, required: true, autocomplete: 'new-password' });
    const webhook = h('input', { type: 'password', maxlength: 2000, placeholder: 'https://...logic.azure.com/...', autocomplete: 'off' });
    const periodicidad = selectorPeriodicidad(15);
    const enviarTeams = casilla('Enviar alertas a Teams', 'Se etiqueta a los coordinadores de la planta activa.', { checked: true });
    const mensajes = h('div');
    const resultadoPrueba = h('div');

    const probar = h('button', { type: 'button', class: 'boton' }, 'Probar conexión con Wolkvox');
    probar.addEventListener('click', async () => {
        probar.disabled = true;
        vaciar(resultadoPrueba, h('p', { class: 'ayuda' }, 'Consultando Wolkvox…'));
        try {
            const r = await api.post('/operaciones/probar-conexion', { servidorWolkvox: servidor.value, token: token.value });
            vaciar(resultadoPrueba, cajaMensaje(r.ok ? 'exito' : 'error', r.mensaje,
                r.estados?.length ? ['Estados que llegaron: ' + r.estados.join(', ')] : []));
        } catch (e) {
            vaciar(resultadoPrueba, cajaError(e));
        } finally {
            probar.disabled = false;
        }
    });

    const guardar = h('button', { type: 'submit', class: 'boton boton-primario' }, 'Crear operación');
    const formulario = h('form', { class: 'formulario', novalidate: true },
        h('div', { class: 'fila-campos' },
            campo('División', division, 'De esta división se toma la planta activa: ASSET, ACTIVITY o SEP.'),
            vehiculo.el),
        h('div', { class: 'fila-campos' },
            campo('Nombre de la operación', nombre, 'Así aparecerá en la página y en las alertas de Teams.'),
            campo('Servidor de Wolkvox', servidor, 'El número de tu operación: https://wv{servidor}.wolkvox.com')),
        campo('Token de la API de Wolkvox', token, 'Se guarda cifrado. Después solo se mostrarán sus últimos 4 caracteres.'),
        h('div', { class: 'botones' }, probar),
        resultadoPrueba,
        h('hr', { class: 'separador' }),
        campo('Enlace de Teams (webhook)', webhook,
            'Opcional por ahora. En el canal de Teams: … > Workflows > "Post to a channel when a webhook request is received". Se guarda cifrado.'),
        enviarTeams.el,
        campo('Reporte automático', periodicidad, 'Los reportes caen en horas fijas: con 15 minutos, a las :00, :15, :30 y :45.'),
        h('p', { class: 'ayuda' }, 'La operación se crea apagada, con reglas de ejemplo. Después cargas la planta activa, revisas las reglas y la activas.'),
        mensajes,
        h('div', { class: 'botones' }, guardar, h('a', { class: 'boton', href: '#/' }, 'Cancelar')));

    formulario.addEventListener('submit', async (e) => {
        e.preventDefault();
        guardar.disabled = true;
        vaciar(mensajes);
        try {
            const op = await api.post('/operaciones', {
                nombre: nombre.value,
                division: division.value,
                vehiculo: vehiculo.valor(),
                servidorWolkvox: servidor.value,
                token: token.value,
                webhookTeams: webhook.value,
                periodicidadMinutos: Number(periodicidad.value),
                activa: false,
                enviarTeams: enviarTeams.input.checked,
                incluirTodosLosAgentes: true,
            });
            aviso(`Operación "${op.nombre}" creada.`, 'exito');
            location.hash = `#/operacion/${op.id}/planta`;
        } catch (err) {
            vaciar(mensajes, cajaError(err));
        } finally {
            guardar.disabled = false;
        }
    });

    vaciar(contenido,
        h('div', { class: 'encabezado-pagina' },
            h('div', {}, h('h1', {}, 'Nueva operación'),
                h('p', {}, 'Llena los datos de Wolkvox. Todo lo demás (planta activa, reglas, tarjeta) se configura después.'))),
        h('div', { class: 'tarjeta' }, formulario));
    division.focus();
}
