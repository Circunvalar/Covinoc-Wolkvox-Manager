// Pestaña Skills: el filtro principal de las alertas. Se eligen una o varias skills y solo se
// reportan los agentes que las tienen. Las skills salen de la planta activa, de Wolkvox o se
// escriben a mano.
import { api } from '../api.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, campo, casilla, fechaHora } from '../ui.js';

export async function vistaSkills(cuerpo, op, recargarCabecera) {
    let estado;
    try {
        estado = await api.get(`/operaciones/${op.id}/skills`);
    } catch (e) {
        vaciar(cuerpo, cajaError(e));
        return;
    }
    const recargar = async (nuevo) => {
        await recargarCabecera();
        estado = nuevo || await api.get(`/operaciones/${op.id}/skills`);
        pintar();
    };

    // ---- Buscar / escribir una skill ----
    const entrada = h('input', { type: 'text', maxlength: 200, placeholder: 'Ej. 12 (el número de la skill en Wolkvox)', autocomplete: 'off' });
    const buscar = h('button', { type: 'submit', class: 'boton boton-primario' }, '🔎 Buscar y agregar al filtro');
    const resultadoBusqueda = h('div');
    const formBuscar = h('form', { class: 'formulario' },
        h('h2', {}, 'Agregar una skill'),
        h('p', { class: 'ayuda' }, 'Escribe el número de la skill en Wolkvox (skill_id). Se consultan en Wolkvox sus agentes; ',
            'si tiene agentes, queda seleccionada como filtro de las alertas.'),
        campo('Skill (skill_id)', entrada),
        resultadoBusqueda,
        h('div', { class: 'botones' }, buscar));

    const enviarBusqueda = async (forzar) => {
        const skill = entrada.value.trim();
        if (!skill) {
            vaciar(resultadoBusqueda, cajaMensaje('error', 'Escribe el nombre de la skill.'));
            return;
        }
        buscar.disabled = true;
        buscar.textContent = 'Buscando…';
        try {
            const r = await api.post(`/operaciones/${op.id}/skills/buscar`, { skill, forzar });
            if (r.guardada) {
                entrada.value = '';
                aviso(r.encontrada
                    ? `Skill "${r.skill}" agregada: ${r.agentesPlanta} agente(s) en la planta, ${r.agentesWolkvox} en Wolkvox.`
                    : `Skill "${r.skill}" guardada como filtro (todavía sin agentes).`, 'exito');
                vaciar(resultadoBusqueda, r.avisos.length ? cajaMensaje('aviso', '', r.avisos) : null);
                await recargar(r.estado);
            } else {
                const guardarIgual = h('button', { type: 'button', class: 'boton boton-chico' }, 'Guardarla igual como filtro');
                guardarIgual.addEventListener('click', () => enviarBusqueda(true));
                vaciar(resultadoBusqueda, cajaMensaje('aviso', '', r.avisos), guardarIgual);
            }
        } catch (e) {
            vaciar(resultadoBusqueda, cajaError(e));
        } finally {
            buscar.disabled = false;
            buscar.textContent = '🔎 Buscar y agregar al filtro';
        }
    };
    formBuscar.addEventListener('submit', (e) => { e.preventDefault(); enviarBusqueda(false); });

    // ---- Mapear todas desde Wolkvox ----
    const mapear = h('button', { class: 'boton' }, '⟳ Consultar las skills de todos los agentes en Wolkvox');
    const resultadoMapeo = h('div');
    mapear.addEventListener('click', async () => {
        mapear.disabled = true;
        mapear.textContent = 'Consultando Wolkvox… (puede tardar unos minutos)';
        try {
            const r = await api.post(`/operaciones/${op.id}/skills/mapear`);
            vaciar(resultadoMapeo, cajaMensaje(r.errores.length ? 'aviso' : 'exito',
                `Se consultaron ${r.agentesConsultados} agente(s): ${r.agentesConSkills} con skills, ${r.skillsEncontradas} skill(s) distintas.`,
                r.errores));
            await recargar(r.estado);
        } catch (e) {
            vaciar(resultadoMapeo, cajaError(e));
        } finally {
            mapear.disabled = false;
            mapear.textContent = '⟳ Consultar las skills de todos los agentes en Wolkvox';
        }
    });

    const contenedor = h('div');
    const pintar = () => vaciar(contenedor, listaSkills(op, estado, recargar));

    pintar();
    vaciar(cuerpo,
        contenedor,
        h('div', { class: 'dos-columnas' },
            h('div', { class: 'tarjeta' }, formBuscar),
            h('div', { class: 'tarjeta' },
                h('h2', {}, 'Traer las skills desde Wolkvox'),
                estado.consultaPorAgente
                    ? [h('p', { class: 'ayuda' }, 'Pregunta a Wolkvox la skill de cada agente de la planta activa y la guarda. ',
                        'Hazlo cuando cambie la planta o las skills de los agentes.'), mapear, resultadoMapeo]
                    : estado.consultaPorSkill
                        ? h('p', { class: 'ayuda' }, 'Wolkvox entrega los agentes de cada skill por su número (skill_id). ',
                            'Escribe ese número en "Agregar una skill": se consultan sus agentes y queda como filtro. ',
                            'Vuelve a buscarla cuando cambien los agentes de la skill.')
                        : h('p', { class: 'ayuda' }, 'La consulta de skills en Wolkvox no está configurada en el servidor. ',
                            `Las skills salen del campo "${estado.campoTiempoReal}" del tiempo real o de las que escribas a mano.`))));
}

function listaSkills(op, estado, recargar) {
    const seleccion = new Set(estado.seleccionadas.map(s => s.toLowerCase()));
    const guardar = h('button', { class: 'boton boton-primario', disabled: true }, 'Guardar selección');
    const casillas = [];

    const filas = estado.skills.map(s => {
        const c = casilla('', null, { checked: seleccion.has(s.nombre.toLowerCase()) });
        c.input.setAttribute('aria-label', `Reportar la skill ${s.nombre}`);
        c.input.addEventListener('change', () => { guardar.disabled = false; });
        casillas.push([s.nombre, c.input]);
        const quitar = s.registrada ? h('button', { class: 'boton boton-chico', title: 'Quitar de la lista' }, 'Quitar') : null;
        quitar?.addEventListener('click', async () => {
            quitar.disabled = true;
            try {
                await recargar(await api.post(`/operaciones/${op.id}/skills/quitar`, { skill: s.nombre }));
                aviso(`Skill "${s.nombre}" quitada.`, 'exito');
            } catch (e) {
                aviso(e.message, 'error');
                quitar.disabled = false;
            }
        });
        return h('tr', {},
            h('td', {}, c.el),
            h('td', {}, h('strong', {}, s.nombre)),
            h('td', {}, String(s.agentesPlanta)),
            h('td', {}, String(s.agentesWolkvox)),
            h('td', { class: 'detalle' }, s.registradaPor ? `${s.registradaPor} · ${fechaHora(s.registradaEn)}` : 'De la planta activa'),
            h('td', {}, quitar));
    });

    guardar.addEventListener('click', async () => {
        guardar.disabled = true;
        const skills = casillas.filter(([, input]) => input.checked).map(([nombre]) => nombre);
        try {
            await recargar(await api.put(`/operaciones/${op.id}/skills/seleccion`, { skills }));
            aviso(skills.length ? `Se reportarán ${skills.length} skill(s).` : 'Sin filtro: se reportan todos los agentes.', 'exito');
        } catch (e) {
            aviso(e.message, 'error');
            guardar.disabled = false;
        }
    });

    return h('div', { class: 'tarjeta' },
        h('h2', {}, 'Skills que se reportan'),
        h('p', { class: 'ayuda' }, 'Las alertas solo incluyen a los agentes que tienen alguna de las skills marcadas, y cada alerta ',
            'dice su skill. Puedes marcar varias. Sin ninguna marcada se reportan todos los agentes.'),
        estado.seleccionadas.length
            ? h('div', { class: 'chips' }, estado.seleccionadas.map(s => h('span', { class: 'chip chip-skill' }, s)))
            : null,
        estado.avisos.length ? cajaMensaje('aviso', '', estado.avisos) : null,
        h('p', { class: 'ayuda' }, `Planta activa: ${estado.agentesPlanta} agente(s), ${estado.agentesConSkills} con skill conocida.`),
        estado.skills.length
            ? h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
                h('thead', {}, h('tr', {}, h('th', {}, 'Reportar'), h('th', {}, 'Skill'), h('th', {}, 'Agentes (planta)'),
                    h('th', {}, 'Agentes (Wolkvox)'), h('th', {}, 'Agregada por'), h('th', {}, ''))),
                h('tbody', {}, filas)))
            : h('p', { class: 'ayuda' }, 'Todavía no hay skills. Agrega la columna "Skills" a la planta activa, consulta Wolkvox o escribe una skill abajo.'),
        estado.skills.length ? h('div', { class: 'botones' }, guardar) : null);
}
