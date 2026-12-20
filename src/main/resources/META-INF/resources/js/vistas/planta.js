// Pestaña Planta activa: de dónde salen los agentes de la campaña (archivo o base de datos),
// con su coordinador y sus skills.
import { api, urlDescarga } from '../api.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, campo, fechaHora } from '../ui.js';

export async function vistaPlanta(cuerpo, op, recargarCabecera) {
    let estado;
    try {
        estado = await api.get(`/operaciones/${op.id}/planta`);
    } catch (e) {
        vaciar(cuerpo, cajaError(e));
        return;
    }

    const archivo = h('input', { type: 'file', accept: '.xlsx,.xls', required: true });
    const colId = h('input', { type: 'text', maxlength: 100, value: estado.columnas.idAgente });
    const colNombre = h('input', { type: 'text', maxlength: 100, value: estado.columnas.nombreAgente });
    const colCoord = h('input', { type: 'text', maxlength: 100, value: estado.columnas.coordinador });
    const colCorreo = h('input', { type: 'text', maxlength: 100, value: estado.columnas.correoCoordinador });
    const colSkills = h('input', { type: 'text', maxlength: 100, value: estado.columnas.skills });
    const hoja = h('input', { type: 'text', maxlength: 100, value: estado.hoja || '', placeholder: 'Vacío = la primera hoja' });
    const mensajes = h('div');

    const subir = h('button', { type: 'submit', class: 'boton boton-primario' }, '⬆ Subir planta activa');
    const formulario = h('form', { class: 'formulario' },
        h('h2', {}, estado.agentes ? 'Reemplazar la planta activa' : 'Subir la planta activa'),
        h('p', { class: 'ayuda' }, 'Un Excel con una fila por agente, su coordinador y sus skills. Solo se etiqueta en Teams a los coordinadores. ',
            'Si tu archivo usa otros nombres de columna, escríbelos aquí: no hace falta cambiar tu Excel.'),
        campo('Archivo Excel', archivo),
        h('div', { class: 'fila-campos' },
            campo('Columna del ID del agente', colId, 'Obligatoria. Debe ser el mismo ID de Wolkvox.'),
            campo('Columna del nombre del agente', colNombre, 'Opcional. Se usa si el ID no coincide.'),
            campo('Columna del coordinador', colCoord, 'Obligatoria.'),
            campo('Columna del correo del coordinador', colCorreo, 'Necesaria para etiquetarlo (correo de Microsoft 365).'),
            campo('Columna de skills', colSkills, 'Opcional. Skills separadas por coma; si no está, se toman de Wolkvox.')),
        campo('Hoja', hoja),
        mensajes,
        h('div', { class: 'botones' }, subir,
            h('a', { class: 'boton', href: urlDescarga('/planta/plantilla') }, '⬇ Descargar plantilla vacía')));

    formulario.addEventListener('submit', async (e) => {
        e.preventDefault();
        if (!archivo.files.length) {
            vaciar(mensajes, cajaMensaje('error', 'Elige el archivo Excel de la planta activa.'));
            return;
        }
        const form = new FormData();
        form.append('archivo', archivo.files[0]);
        form.append('columnaId', colId.value);
        form.append('columnaNombre', colNombre.value);
        form.append('columnaCoordinador', colCoord.value);
        form.append('columnaCorreo', colCorreo.value);
        form.append('columnaSkills', colSkills.value);
        form.append('hoja', hoja.value);
        subir.disabled = true;
        vaciar(mensajes);
        try {
            await api.subir(`/operaciones/${op.id}/planta`, form);
            aviso('Planta activa cargada.', 'exito');
            await recargarCabecera();
            await vistaPlanta(cuerpo, op, recargarCabecera);
        } catch (err) {
            vaciar(mensajes, cajaError(err));
            subir.disabled = false;
        }
    });

    const resumen = estado.agentes
        ? h('div', { class: 'tarjeta' },
            h('h2', {}, 'Planta activa actual'),
            h('dl', { class: 'op-datos' },
                h('dt', {}, 'Archivo'), h('dd', {}, estado.archivo || '—'),
                h('dt', {}, 'Cargado'), h('dd', {}, fechaHora(estado.cargadoEn)),
                h('dt', {}, 'Agentes'), h('dd', {}, String(estado.agentes)),
                h('dt', {}, 'Coordinadores'), h('dd', {}, String(estado.coordinadores)),
                h('dt', {}, 'Con skills'), h('dd', {}, `${estado.agentesConSkills} agente(s)`)),
            estado.advertencias?.length ? cajaMensaje('aviso', 'Avisos de la última carga:', estado.advertencias) : null,
            h('div', { class: 'botones' },
                h('a', { class: 'boton', href: urlDescarga(`/operaciones/${op.id}/planta/excel`) }, '⬇ Descargar planta activa actual')))
        : h('div', { class: 'tarjeta' }, cajaMensaje('aviso',
            'Esta operación todavía no tiene planta activa. Sin ella, las alertas salen sin coordinador y no se etiqueta a nadie.'));

    const muestra = estado.muestra?.length
        ? h('div', { class: 'tarjeta' },
            h('h2', {}, estado.agentes > estado.muestra.length ? `Primeros ${estado.muestra.length} de ${estado.agentes} agentes` : 'Agentes cargados'),
            h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
                h('thead', {}, h('tr', {}, h('th', {}, 'ID agente'), h('th', {}, 'Agente'), h('th', {}, 'Skills'), h('th', {}, 'Coordinador'), h('th', {}, 'Correo'))),
                h('tbody', {}, estado.muestra.map(f => h('tr', {},
                    h('td', { class: 'mono' }, f.idAgente), h('td', {}, f.nombreAgente || ''),
                    h('td', {}, f.skills || h('span', { class: 'detalle' }, '—')), h('td', {}, f.coordinador),
                    h('td', {}, f.correoCoordinador || h('span', { class: 'detalle' }, 'sin correo'))))))))
        : null;

    const baseDatos = estado.origen === 'BASE_DATOS';
    vaciar(cuerpo,
        selectorOrigen(op, estado, async () => { await recargarCabecera(); await vistaPlanta(cuerpo, op, recargarCabecera); }),
        baseDatos ? null : resumen,
        baseDatos ? null : h('div', { class: 'tarjeta' }, formulario),
        baseDatos ? null : muestra);
}

/** Interruptor entre archivo (lo de hoy) y base de datos Postgres (cuando esté configurada). */
function selectorOrigen(op, estado, recargar) {
    const opcion = (valor, titulo, ayuda) => {
        const sinConfigurar = valor === 'BASE_DATOS' && !estado.baseDatos.configurada && estado.origen !== valor;
        const input = h('input', { type: 'radio', name: 'origen-planta', value: valor, checked: estado.origen === valor,
            disabled: sinConfigurar });
        input.addEventListener('change', async () => {
            try {
                await api.put(`/operaciones/${op.id}/planta/origen`, { origen: valor });
                aviso(valor === 'BASE_DATOS' ? 'La planta activa se leerá de la base de datos.' : 'La planta activa se toma del archivo.', 'exito');
                await recargar();
            } catch (e) {
                aviso(e.message, 'error');
                await recargar();
            }
        });
        return h('label', { class: 'check' }, input, h('span', {}, titulo, h('span', { class: 'ayuda' }, ayuda)));
    };
    const resultado = h('div');
    const probar = h('button', { class: 'boton' }, '🔌 Probar la base de datos');
    probar.addEventListener('click', async () => {
        probar.disabled = true;
        try {
            const r = await api.post(`/operaciones/${op.id}/planta/probar-base-datos`);
            vaciar(resultado, cajaMensaje(r.exito ? 'exito' : 'error', r.mensaje),
                r.muestra.length ? h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
                    h('thead', {}, h('tr', {}, ['Extensión Wolkvox', 'Agente', 'Skills', 'Coordinador', 'Correo'].map(t => h('th', {}, t)))),
                    h('tbody', {}, r.muestra.map(f => h('tr', {}, h('td', { class: 'mono' }, f.idAgente), h('td', {}, f.nombreAgente),
                        h('td', {}, f.skills), h('td', {}, f.coordinador), h('td', {}, f.correoCoordinador))))))
                    : null);
        } catch (e) {
            vaciar(resultado, cajaError(e));
        } finally {
            probar.disabled = false;
        }
    });
    const bd = estado.baseDatos;
    return h('div', { class: 'tarjeta' },
        h('h2', {}, 'De dónde sale la planta activa'),
        h('div', { class: 'opciones-origen' },
            opcion('BASE_DATOS', `Base de datos de la división${op.division ? ' ' + op.division : ''}`, bd.configurada
                ? (op.division && op.vehiculo
                    ? `Se lee en cada reporte (solo lectura) con las personas del vehículo "${op.vehiculo}".`
                        + (op.division === 'ASSET' ? ' La extensión sale de la columna EXTENSIÓN WOLKVOX.'
                            : ' La extensión se busca en Wolkvox por el DOCUMENTO.')
                    : 'Elige la división y el vehículo de la campaña en la pestaña General.')
                : `Pendiente: falta configurar en el .env ${bd.faltantes.join(', ')}.`),
            opcion('ARCHIVO', 'Archivo Excel (respaldo)', 'Se sube aquí y queda guardado.')),
        h('p', { class: 'ayuda' }, 'Solo se notifica en Teams a las personas que están en la planta activa. Los correos de los coordinadores se ponen en Configuración > Coordinadores.'),
        bd.configurada ? h('div', { class: 'botones' }, probar) : null,
        resultado);
}
