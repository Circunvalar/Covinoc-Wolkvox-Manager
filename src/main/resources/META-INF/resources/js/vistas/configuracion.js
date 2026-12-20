// Configuración general: apariencia (claro / oscuro), sesión, coordinadores con su correo,
// reportes generales por división e información de la aplicación.
import { api, urlDescarga } from '../api.js';
import { h, vaciar, aviso, cajaError, cajaMensaje, campo, fechaHora, DIVISIONES } from '../ui.js';

const TEMAS = [
    ['claro', 'Claro', 'Fondo blanco.'],
    ['oscuro', 'Oscuro', 'Fondo oscuro, cansa menos la vista de noche.'],
    ['sistema', 'Igual que el equipo', 'Sigue el modo claro u oscuro de Windows.'],
];

export async function vistaConfiguracion(contenido, sesion) {
    let info = null;
    try {
        info = await api.get('/info');
    } catch (e) { /* la información es opcional */ }

    vaciar(contenido,
        h('div', { class: 'encabezado-pagina' },
            h('div', {}, h('h1', {}, 'Configuración general'),
                h('p', {}, 'Ajustes de la aplicación que no dependen de una campaña.'))),
        h('div', { class: 'config-grilla' },
            seccionApariencia(),
            seccionSesion(sesion),
            seccionInformacion(info)),
        seccionReportesDivision(info),
        seccionCoordinadores());
}

// ---------------------------------------------------------------------
// Coordinadores: salen de las tablas de las 3 divisiones; el correo se pone a mano
// y queda en datos/coordinadores.xlsx (uno por nombre de coordinador).
// ---------------------------------------------------------------------
function seccionCoordinadores() {
    const cuerpo = h('div', {}, h('p', { class: 'cargando' }, 'Leyendo los coordinadores de la base…'));
    const filtro = h('input', { type: 'search', id: 'filtro-coordinadores', placeholder: 'Buscar coordinador, vehículo o correo', autocomplete: 'off' });
    const soloSinCorreo = h('input', { type: 'checkbox', id: 'solo-sin-correo' });
    const recargar = h('button', { type: 'button', class: 'boton' }, 'Volver a leer la base');
    let datos = null;

    async function cargar(forzar = false) {
        recargar.disabled = true;
        try {
            datos = await api.get('/coordinadores' + (forzar ? '?recargar=true' : ''));
            pintar();
        } catch (e) {
            vaciar(cuerpo, cajaError(e));
        } finally {
            recargar.disabled = false;
        }
    }

    function pintar() {
        const texto = filtro.value.trim().toLowerCase();
        const visibles = datos.coordinadores.filter(c =>
            (!soloSinCorreo.checked || !c.correo)
            && (!texto || [c.nombre, c.correo, c.division, ...c.vehiculos].join(' ').toLowerCase().includes(texto)));
        vaciar(cuerpo,
            !datos.baseConfigurada ? cajaMensaje('aviso', 'La base analítica no está configurada en el .env: solo se ven los coordinadores que ya están en el Excel.') : null,
            datos.errores.length ? cajaMensaje('error', 'No se pudieron leer algunas divisiones', datos.errores) : null,
            h('p', { class: 'ayuda' }, `${datos.coordinadores.length} coordinador(es) · ${datos.sinCorreo} sin correo · archivo: `,
                h('code', {}, datos.archivo)),
            visibles.length
                ? h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
                    h('thead', {}, h('tr', {}, ['Coordinador', 'División', 'Vehículos', 'Personas', 'Correo', ''].map(t => h('th', {}, t)))),
                    h('tbody', {}, visibles.map(filaCoordinador))))
                : h('p', { class: 'ayuda' }, 'Ningún coordinador coincide con la búsqueda.'));
    }

    function filaCoordinador(c) {
        const correo = h('input', { type: 'email', maxlength: 200, value: c.correo || '', placeholder: 'nombre@empresa.com',
            'aria-label': `Correo de ${c.nombre}` });
        const guardar = h('button', { type: 'button', class: 'boton boton-chico', disabled: true }, 'Guardar');
        correo.addEventListener('input', () => { guardar.disabled = correo.value.trim() === (c.correo || ''); });
        const enviar = async () => {
            guardar.disabled = true;
            try {
                const nuevo = await api.put('/coordinadores', { nombre: c.nombre, correo: correo.value });
                Object.assign(c, nuevo);
                datos.sinCorreo = datos.coordinadores.filter(k => k.enBase && !k.correo).length;
                aviso(`Correo de ${c.nombre} guardado.`, 'exito');
                pintar();
            } catch (e) {
                aviso(e.message, 'error');
                guardar.disabled = false;
            }
        };
        guardar.addEventListener('click', enviar);
        correo.addEventListener('keydown', (e) => { if (e.key === 'Enter' && !guardar.disabled) enviar(); });
        return h('tr', {},
            h('td', {}, c.nombre, !c.enBase ? h('span', { class: 'ayuda' }, ' (ya no está en la base)') : null),
            h('td', {}, c.division || '—'),
            h('td', { class: 'celda-vehiculos' }, c.vehiculos.join(', ') || '—'),
            h('td', { class: 'numero' }, c.agentes),
            h('td', { class: 'celda-correo' }, correo),
            h('td', {}, guardar));
    }

    filtro.addEventListener('input', () => datos && pintar());
    soloSinCorreo.addEventListener('change', () => datos && pintar());
    recargar.addEventListener('click', () => cargar(true));
    cargar();

    return h('section', { class: 'tarjeta' },
        h('h2', {}, 'Coordinadores'),
        h('p', { class: 'ayuda' }, 'Salen de las tablas de ASSET, ACTIVITY y SEP. El correo es uno por coordinador y se usa para etiquetarlo en Teams. '
            + 'Se guarda en un Excel que también puedes abrir y corregir a mano.'),
        h('div', { class: 'barra-filtros' },
            filtro,
            h('label', { class: 'check', for: 'solo-sin-correo' }, soloSinCorreo, h('span', {}, 'Solo sin correo')),
            recargar,
            h('a', { class: 'boton', href: urlDescarga('/coordinadores/excel') }, 'Descargar Excel')),
        cuerpo);
}

// ---------------------------------------------------------------------
// Reporte general por división: todas las campañas de ASSET, ACTIVITY o SEP juntas.
// ---------------------------------------------------------------------
function seccionReportesDivision(info) {
    const hoy = (info?.horaServidor || new Date().toISOString()).slice(0, 10);
    const division = h('select', { id: 'reporte-division' }, DIVISIONES.map(([v, t]) => h('option', { value: v }, t)));
    const desde = h('input', { type: 'date', id: 'reporte-desde', value: hoy, max: hoy });
    const hasta = h('input', { type: 'date', id: 'reporte-hasta', value: hoy, max: hoy });
    const resultado = h('div');
    const ver = h('button', { type: 'button', class: 'boton boton-primario' }, 'Ver reporte');
    const excel = h('a', { class: 'boton' }, 'Descargar Excel');
    const consulta = () => `?desde=${desde.value}&hasta=${hasta.value}`;
    const actualizarEnlace = () => excel.setAttribute('href', urlDescarga(`/divisiones/${division.value}/reporte/excel${consulta()}`));

    const rapido = (texto, dias) => {
        const b = h('button', { type: 'button', class: 'boton boton-chico' }, texto);
        b.addEventListener('click', () => {
            const fin = new Date(hoy + 'T12:00:00');
            const inicio = new Date(fin);
            inicio.setDate(fin.getDate() - dias);
            desde.value = inicio.toISOString().slice(0, 10);
            hasta.value = hoy;
            actualizarEnlace();
            cargar();
        });
        return b;
    };

    async function cargar() {
        ver.disabled = true;
        vaciar(resultado, h('p', { class: 'cargando' }, 'Calculando…'));
        try {
            const r = await api.get(`/divisiones/${division.value}/reporte${consulta()}`);
            vaciar(resultado, pintarReporte(r));
        } catch (e) {
            vaciar(resultado, cajaError(e));
        } finally {
            ver.disabled = false;
        }
    }

    [division, desde, hasta].forEach(c => c.addEventListener('change', actualizarEnlace));
    ver.addEventListener('click', cargar);
    actualizarEnlace();

    return h('section', { class: 'tarjeta' },
        h('h2', {}, 'Reportes por división'),
        h('p', { class: 'ayuda' }, 'Junta las alertas de todas las campañas de una división. Incluye también a las personas que no se notificaron por no estar en la base.'),
        h('div', { class: 'barra-filtros' },
            campo('División', division), campo('Desde', desde), campo('Hasta', hasta)),
        h('div', { class: 'botones' }, ver, excel, rapido('Hoy', 0), rapido('Últimos 7 días', 6), rapido('Últimos 30 días', 29)),
        resultado);
}

function pintarReporte(r) {
    const tabla = (titulo, filas, max = 15) => h('div', { class: 'tabla-contenedor' }, h('table', { class: 'tabla' },
        h('thead', {}, h('tr', {}, [titulo, 'Alertas', 'Agentes'].map(t => h('th', {}, t)))),
        h('tbody', {}, filas.slice(0, max).map(f => h('tr', {}, h('td', {}, f.nombre),
            h('td', { class: 'numero' }, f.alertas), h('td', { class: 'numero' }, f.agentes)))),
        filas.length > max ? h('caption', { class: 'ayuda' }, `Se muestran ${max} de ${filas.length}; el resto está en el Excel.`) : null));
    const rango = r.desde === r.hasta ? r.desde : `${r.desde} a ${r.hasta}`;
    if (!r.alertas) {
        return cajaMensaje('info', `Sin alertas en ${r.division} (${rango}).`,
            r.campanas ? [] : ['Esta división todavía no tiene campañas configuradas.']);
    }
    return h('div', { class: 'reporte-division' },
        h('dl', { class: 'cifras' },
            h('div', {}, h('dt', {}, 'Alertas'), h('dd', {}, r.alertas)),
            h('div', {}, h('dt', {}, 'Agentes'), h('dd', {}, r.agentes)),
            h('div', {}, h('dt', {}, 'Campañas'), h('dd', {}, r.campanas)),
            h('div', {}, h('dt', {}, 'Rango'), h('dd', { class: 'cifra-texto' }, rango))),
        h('div', { class: 'config-grilla' },
            h('div', {}, h('h3', {}, 'Por campaña'), tabla('Campaña', r.porCampana)),
            h('div', {}, h('h3', {}, 'Por coordinador'), tabla('Coordinador', r.porCoordinador)),
            h('div', {}, h('h3', {}, 'Por estado'), tabla('Estado', r.porEstado)),
            r.porDia.length > 1 ? h('div', {}, h('h3', {}, 'Por día'), tabla('Día', r.porDia, 31)) : null));
}

function seccionApariencia() {
    const actual = window.temaAlertas?.actual() || 'sistema';
    const opciones = TEMAS.map(([valor, titulo, ayuda]) => {
        const radio = h('input', { type: 'radio', name: 'tema', id: `tema-${valor}`, value: valor, checked: valor === actual });
        radio.addEventListener('change', () => {
            window.temaAlertas?.elegir(valor);
            aviso(`Modo ${titulo.toLowerCase()} aplicado.`, 'exito');
        });
        return h('label', { class: 'check', for: `tema-${valor}` }, radio, h('span', {}, titulo, h('span', { class: 'ayuda' }, ayuda)));
    });
    return h('section', { class: 'tarjeta' },
        h('h2', {}, 'Apariencia'),
        h('div', { class: 'opciones-origen', role: 'radiogroup', 'aria-label': 'Modo de color' }, opciones),
        h('p', { class: 'ayuda' }, 'Se guarda en este navegador.'));
}

function seccionSesion(s) {
    if (!s) {
        return h('section', { class: 'tarjeta' }, h('h2', {}, 'Mi sesión'), h('p', { class: 'ayuda' }, 'No se pudo leer la sesión.'));
    }
    let salir = null;
    if (s.urlSalir) {
        salir = h('a', { class: 'boton boton-peligro', href: s.urlSalir }, 'Cerrar sesión');
    } else if (s.loginLocal && s.usuario) {
        salir = h('button', { type: 'button', class: 'boton boton-peligro' }, 'Cerrar sesión');
        salir.addEventListener('click', async () => {
            try { await api.post('/acceso/salir'); } finally { location.replace('/login.html'); }
        });
    }
    return h('section', { class: 'tarjeta' },
        h('h2', {}, 'Mi sesión'),
        h('dl', { class: 'op-datos' },
            h('dt', {}, 'Nombre'), h('dd', {}, s.nombre || '—'),
            s.usuario ? [h('dt', {}, 'Usuario'), h('dd', {}, s.usuario)] : null,
            h('dt', {}, 'Rol'), h('dd', {}, s.esAdmin ? 'Administrador' : 'Usuario')),
        h('div', { class: 'botones' },
            s.loginLocal && s.usuario && !s.maestro ? h('a', { class: 'boton', href: '#/clave' }, 'Cambiar mi clave') : null,
            s.loginLocal && s.esAdmin ? h('a', { class: 'boton', href: '#/usuarios' }, 'Administrar usuarios') : null,
            salir),
        !salir ? h('p', { class: 'ayuda' }, 'Sin inicio de sesión: la aplicación solo se abre desde este equipo.') : null);
}

function seccionInformacion(info) {
    return h('section', { class: 'tarjeta' },
        h('h2', {}, 'Información'),
        info
            ? h('dl', { class: 'op-datos' },
                h('dt', {}, 'Zona horaria'), h('dd', {}, info.zonaHoraria),
                h('dt', {}, 'Hora del servidor'), h('dd', {}, fechaHora(info.horaServidor)))
            : h('p', { class: 'ayuda' }, 'No se pudo consultar la información del servidor.'),
        h('p', { class: 'ayuda' }, 'Registros: logs/covinoc-wolkvox-manager.log, logs/errores.log y logs/auditoria.log.'));
}
