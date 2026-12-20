// Pestaña Tarjeta de Teams: editor visual / avanzado con vista previa en vivo.
// La vista previa la arma el servidor con el mismo código que el envío real, así lo que se ve
// es exactamente lo que llega a Teams.
import { api } from '../api.js';
import { mensajeTeams } from '../adaptive.js';
import { protegerSalida } from '../navegacion.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, campo, casilla, confirmar, debounce } from '../ui.js';

const NOMBRES_COLOR = { DEFAULT: 'Normal', ACCENT: 'Azul', GOOD: 'Verde', WARNING: 'Amarillo', ATTENTION: 'Rojo' };

export async function vistaTarjeta(cuerpo, op) {
    let ayuda, guardada;
    try {
        [ayuda, guardada] = await Promise.all([api.get('/tarjeta/ayuda'), api.get(`/operaciones/${op.id}/tarjeta`)]);
    } catch (e) {
        vaciar(cuerpo, cajaError(e));
        return;
    }

    let plantilla = structuredClone(guardada);
    let guardadaJson = JSON.stringify(guardada);
    let ultimoCampoTexto = null;
    let pedido = 0;

    const sucio = () => JSON.stringify(plantilla) !== guardadaJson;
    protegerSalida((silencioso) => !sucio() || (!silencioso && confirm('La tarjeta tiene cambios sin guardar. ¿Salir igual?')));

    const panelEditor = h('div');
    const panelVista = h('div', { class: 'teams' }, h('p', { class: 'ayuda' }, 'Cargando vista previa…'));
    const avisosVista = h('div');
    const tamano = h('span', { class: 'tamano' });
    const estadoGuardado = h('span', { class: 'estado-guardado' });
    const mensajes = h('div');

    // ---------------------------------------------------------------
    // Vista previa
    // ---------------------------------------------------------------
    const actualizarVista = async () => {
        const mio = ++pedido;
        try {
            const r = await api.post(`/operaciones/${op.id}/tarjeta/vista-previa`, plantilla);
            if (mio !== pedido) return;
            panelVista.classList.remove('desactualizada');
            vaciar(panelVista, mensajeTeams(r.tarjeta));
            vaciar(avisosVista, r.advertencias?.length ? cajaMensaje('aviso', 'Revisa:', r.advertencias) : null);
            tamano.textContent = `Tamaño: ${(r.bytes / 1024).toFixed(1)} KB de 28 KB · ${r.filasMostradas} fila(s) máx.`;
        } catch (e) {
            if (mio !== pedido) return;
            vaciar(avisosVista, cajaError(e));
            panelVista.classList.add('desactualizada');
        }
    };
    const programarVista = debounce(actualizarVista, 350);

    const cambio = () => {
        estadoGuardado.textContent = sucio() ? '● Cambios sin guardar' : 'Todo guardado';
        estadoGuardado.classList.toggle('pendiente', sucio());
        programarVista();
    };

    // ---------------------------------------------------------------
    // Controles comunes
    // ---------------------------------------------------------------
    const texto = (clave, etiqueta, ayudaTexto, { area = false, max = 300 } = {}) => {
        const el = h(area ? 'textarea' : 'input', area ? { rows: 3, maxlength: max } : { type: 'text', maxlength: max });
        el.value = plantilla[clave] ?? '';
        el.addEventListener('input', () => { plantilla[clave] = el.value; cambio(); });
        el.addEventListener('focus', () => { ultimoCampoTexto = el; });
        return campo(etiqueta, el, ayudaTexto);
    };

    const insertarVariable = (nombre) => {
        const el = ultimoCampoTexto;
        if (!el || !document.body.contains(el)) {
            aviso('Primero haz clic en el texto donde quieres poner la variable.');
            return;
        }
        const insertar = plantilla.modo === 'AVANZADO' ? '${' + nombre + '}' : '{' + nombre + '}';
        const ini = el.selectionStart ?? el.value.length;
        const fin = el.selectionEnd ?? el.value.length;
        el.value = el.value.slice(0, ini) + insertar + el.value.slice(fin);
        el.selectionStart = el.selectionEnd = ini + insertar.length;
        el.focus();
        el.dispatchEvent(new Event('input'));
    };

    const chipsVariables = (variables, titulo) => h('div', { class: 'campo' },
        h('span', { class: 'etiqueta' }, titulo),
        h('div', { class: 'chips' }, Object.entries(variables).map(([nombre, descripcion]) =>
            h('button', { type: 'button', class: 'chip chip-variable', title: descripcion, onclick: () => insertarVariable(nombre) },
                plantilla.modo === 'AVANZADO' ? '${' + nombre + '}' : '{' + nombre + '}'))));

    // ---------------------------------------------------------------
    // Modo visual
    // ---------------------------------------------------------------
    const editorVisual = () => {
        const color = h('select', {}, ayuda.colores.map(c => h('option', { value: c, selected: c === plantilla.colorTitulo }, NOMBRES_COLOR[c] || c)));
        color.addEventListener('change', () => { plantilla.colorTitulo = color.value; cambio(); });

        const agrupar = casilla('Agrupar las alertas por coordinador', 'Cada coordinador queda etiquetado (@) en su grupo.',
            { checked: plantilla.agruparPorCoordinador });
        const zonaGrupo = h('div', { class: 'formulario' });
        const dibujarGrupo = () => vaciar(zonaGrupo, plantilla.agruparPorCoordinador ? [
            texto('encabezadoGrupo', 'Encabezado de cada grupo', 'Puedes usar {coordinador} (se etiqueta) y {cantidad}.'),
            texto('textoSinCoordinador', 'Texto para agentes sin coordinador', 'Se muestra en lugar del coordinador cuando el agente no está en la planta activa.'),
        ] : []);
        agrupar.input.addEventListener('change', () => { plantilla.agruparPorCoordinador = agrupar.input.checked; dibujarGrupo(); cambio(); });
        dibujarGrupo();

        const resaltar = casilla('Resaltar en rojo cuánto se pasó (Exceso)', null, { checked: plantilla.resaltarExceso });
        resaltar.input.addEventListener('change', () => { plantilla.resaltarExceso = resaltar.input.checked; cambio(); });

        const maxFilas = h('input', { type: 'number', min: 1, max: 100, value: plantilla.maxFilas });
        maxFilas.addEventListener('input', () => { plantilla.maxFilas = Math.max(1, Math.min(100, Number(maxFilas.value) || 1)); cambio(); });

        const listaColumnas = h('div', { class: 'columnas-editor' });
        const dibujarColumnas = () => vaciar(listaColumnas, plantilla.columnas.map((col, i) => {
            const visible = h('input', { type: 'checkbox', checked: col.visible, 'aria-label': 'Mostrar columna' });
            const titulo = h('input', { type: 'text', value: col.titulo, maxlength: 40, 'aria-label': 'Título de la columna' });
            const fila = h('div', { class: `columna-editor ${col.visible ? '' : 'oculta'}` },
                visible,
                h('div', {}, titulo, h('div', { class: 'nombre-campo' }, campoDe(col.campo))),
                h('button', { type: 'button', class: 'boton boton-icono', title: 'Subir', 'aria-label': 'Subir', disabled: i === 0,
                    onclick: () => { mover(i, -1); } }, '↑'),
                h('button', { type: 'button', class: 'boton boton-icono', title: 'Bajar', 'aria-label': 'Bajar', disabled: i === plantilla.columnas.length - 1,
                    onclick: () => { mover(i, 1); } }, '↓'));
            visible.addEventListener('change', () => { col.visible = visible.checked; fila.classList.toggle('oculta', !col.visible); cambio(); });
            titulo.addEventListener('input', () => { col.titulo = titulo.value; cambio(); });
            return fila;
        }));
        const mover = (i, delta) => {
            const [col] = plantilla.columnas.splice(i, 1);
            plantilla.columnas.splice(i + delta, 0, col);
            dibujarColumnas();
            cambio();
        };
        const campoDe = (clave) => ayuda.campos.find(c => c.campo === clave)?.tituloPorDefecto || clave;
        dibujarColumnas();

        return h('div', { class: 'formulario' },
            h('h3', {}, 'Encabezado'),
            h('div', { class: 'fila-campos' }, texto('titulo', 'Título'), campo('Color del título', color)),
            texto('subtitulo', 'Subtítulo', 'Haz clic abajo en una variable para insertarla donde está el cursor.', { max: 500 }),
            texto('mensaje', 'Mensaje (opcional)', 'Un texto antes de la lista. **negrita** y _cursiva_ funcionan como en Teams.', { area: true, max: 2000 }),
            chipsVariables(soloTexto(ayuda.variables), 'Variables disponibles'),
            h('hr', { class: 'separador' }),
            h('h3', {}, 'Agrupación'),
            agrupar.el,
            zonaGrupo,
            h('hr', { class: 'separador' }),
            h('h3', {}, 'Columnas de cada alerta'),
            h('p', { class: 'ayuda' }, 'Marca las que quieres ver, cámbiales el título y ordénalas con las flechas.'),
            listaColumnas,
            resaltar.el,
            campo('Máximo de alertas en la tarjeta', maxFilas, 'Si hay más, la tarjeta dice cuántas faltan. El Excel del reporte siempre trae todas.'),
            h('hr', { class: 'separador' }),
            texto('piePagina', 'Pie de la tarjeta (opcional)', 'Ej. Reporte: {archivo}', { max: 500 }));
    };

    // ---------------------------------------------------------------
    // Modo avanzado (JSON)
    // ---------------------------------------------------------------
    const editorAvanzado = () => {
        const area = h('textarea', { class: 'json-editor', spellcheck: 'false', 'aria-label': 'JSON de la tarjeta' });
        area.value = plantilla.jsonAvanzado || '';
        area.addEventListener('input', () => { plantilla.jsonAvanzado = area.value; cambio(); });
        area.addEventListener('focus', () => { ultimoCampoTexto = area; });
        area.addEventListener('keydown', (e) => {
            if (e.key === 'Tab') {
                e.preventDefault();
                const ini = area.selectionStart;
                area.value = area.value.slice(0, ini) + '  ' + area.value.slice(area.selectionEnd);
                area.selectionStart = area.selectionEnd = ini + 2;
                area.dispatchEvent(new Event('input'));
            }
        });

        const formatear = h('button', { type: 'button', class: 'boton boton-chico' }, 'Ordenar el JSON');
        formatear.addEventListener('click', () => {
            try {
                area.value = JSON.stringify(JSON.parse(area.value), null, 2);
                area.dispatchEvent(new Event('input'));
            } catch (e) {
                aviso('El JSON tiene un error: ' + e.message, 'error');
            }
        });
        const desdeVisual = h('button', { type: 'button', class: 'boton boton-chico' }, 'Generar desde el modo visual');
        desdeVisual.addEventListener('click', async () => {
            if (area.value.trim() && !(await confirmar('Reemplazar el JSON',
                'Se reemplazará el JSON actual por el diseño del modo visual.', { textoBoton: 'Reemplazar' }))) return;
            const r = await api.post('/tarjeta/json-avanzado', { ...plantilla, modo: 'VISUAL' });
            area.value = r.json;
            area.dispatchEvent(new Event('input'));
        });

        return h('div', { class: 'formulario' },
            cajaMensaje('info', 'Modo avanzado: editas el JSON de la Adaptive Card.', [
                'Variables con ${nombre}. Para repetir un elemento por cada grupo o alerta: "$data": "${grupos}" o "$data": "${alertas}".',
                'Para mostrar algo solo a veces: "$when": "${hay_mas}". Es la misma sintaxis del Adaptive Cards Designer de Microsoft (adaptivecards.io/designer).',
                'Los coordinadores se etiquetan solos cuando usas ${coordinador}.',
            ]),
            h('div', { class: 'botones' }, desdeVisual, formatear),
            area,
            chipsVariables(soloTexto(ayuda.variables), 'Variables generales'),
            chipsVariables(ayuda.variablesGrupo, 'Dentro de "$data": "${grupos}"'),
            chipsVariables(ayuda.variablesAlerta, 'Dentro de "$data": "${alertas}"'));
    };

    // ---------------------------------------------------------------
    // Armado de la pantalla
    // ---------------------------------------------------------------
    const botonVisual = h('button', { type: 'button' }, 'Visual');
    const botonAvanzado = h('button', { type: 'button' }, 'Avanzado (JSON)');
    const dibujarEditor = () => {
        botonVisual.classList.toggle('activo', plantilla.modo !== 'AVANZADO');
        botonAvanzado.classList.toggle('activo', plantilla.modo === 'AVANZADO');
        vaciar(panelEditor, plantilla.modo === 'AVANZADO' ? editorAvanzado() : editorVisual());
    };
    botonVisual.addEventListener('click', async () => {
        if (plantilla.modo === 'VISUAL') return;
        if (!(await confirmar('Volver al modo visual',
            'La tarjeta usará el diseño del formulario visual. Tu JSON se conserva por si vuelves al modo avanzado.', { textoBoton: 'Usar modo visual' }))) return;
        plantilla.modo = 'VISUAL';
        dibujarEditor();
        cambio();
    });
    botonAvanzado.addEventListener('click', async () => {
        if (plantilla.modo === 'AVANZADO') return;
        if (!plantilla.jsonAvanzado) {
            const r = await api.post('/tarjeta/json-avanzado', plantilla);
            plantilla.jsonAvanzado = r.json;
        }
        plantilla.modo = 'AVANZADO';
        dibujarEditor();
        cambio();
    });

    const guardar = h('button', { class: 'boton boton-primario' }, 'Guardar tarjeta');
    guardar.addEventListener('click', async () => {
        guardar.disabled = true;
        vaciar(mensajes);
        try {
            const r = await api.put(`/operaciones/${op.id}/tarjeta`, plantilla);
            guardadaJson = JSON.stringify(r);
            plantilla = structuredClone(r);
            dibujarEditor();
            cambio();
            aviso('Tarjeta guardada. Se usa desde el próximo reporte.', 'exito');
        } catch (e) {
            vaciar(mensajes, cajaError(e));
        } finally {
            guardar.disabled = false;
        }
    });

    const probar = h('button', { class: 'boton' }, 'Enviar prueba a Teams');
    probar.addEventListener('click', async () => {
        probar.disabled = true;
        vaciar(mensajes);
        try {
            const r = await api.post(`/operaciones/${op.id}/tarjeta/prueba`, plantilla);
            vaciar(mensajes, cajaMensaje(r.ok ? 'exito' : 'error', r.mensaje));
        } catch (e) {
            vaciar(mensajes, cajaError(e));
        } finally {
            probar.disabled = false;
        }
    });

    const descartar = h('button', { class: 'boton' }, 'Descartar cambios');
    descartar.addEventListener('click', () => {
        plantilla = JSON.parse(guardadaJson);
        dibujarEditor();
        cambio();
    });

    const porDefecto = h('button', { class: 'boton' }, 'Restaurar diseño original');
    porDefecto.addEventListener('click', async () => {
        if (!(await confirmar('Restaurar diseño original', 'La tarjeta vuelve al diseño de fábrica (todavía no se guarda).', { textoBoton: 'Restaurar' }))) return;
        plantilla = structuredClone(ayuda.porDefecto);
        dibujarEditor();
        cambio();
    });

    vaciar(cuerpo,
        h('div', { class: 'editor' },
            h('div', { class: 'tarjeta' },
                h('div', { class: 'modos', role: 'tablist', 'aria-label': 'Modo del editor' }, botonVisual, botonAvanzado),
                panelEditor),
            h('div', { class: 'editor-vista' },
                h('div', { class: 'tarjeta' },
                    h('h3', {}, 'Vista previa en Teams'),
                    h('p', { class: 'ayuda' }, 'Con datos de ejemplo. Así se verá el mensaje en el canal.'),
                    panelVista,
                    h('p', {}, tamano),
                    avisosVista,
                    mensajes,
                    h('div', { class: 'botones' }, guardar, estadoGuardado),
                    h('div', { class: 'botones' }, probar, descartar, porDefecto)))));

    dibujarEditor();
    cambio();
}

/** Las listas (grupos, alertas) no sirven en un texto simple del modo visual. */
function soloTexto(variables) {
    return Object.fromEntries(Object.entries(variables).filter(([n]) => n !== 'grupos' && n !== 'alertas'));
}
