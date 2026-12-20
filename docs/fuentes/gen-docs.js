const fs = require('fs');
const path = require('path');
const {
  Document, Packer, Paragraph, TextRun, HeadingLevel, AlignmentType, Table, TableRow, TableCell,
  WidthType, ShadingType, BorderStyle, ImageRun, PageBreak, Header, Footer, PageNumber,
  TableOfContents, LevelFormat, VerticalAlign,
} = require('docx');
const D = require('./datos.js');
const P = D.PROYECTO;

const OUT = process.argv[2] || 'salida';
fs.mkdirSync(OUT, { recursive: true });

const AZUL = '1F4E79', AZUL_CLARO = 'DEEAF6', GRIS = 'F2F2F2';
const ANCHO = 9360; // carta, márgenes de 1"

// ---------------- utilidades
const t = (text, o = {}) => new TextRun({ text, ...o });
function p(contenido, o = {}) {
  const runs = Array.isArray(contenido) ? contenido : [typeof contenido === 'string' ? ricos(contenido) : contenido].flat();
  return new Paragraph({ children: runs, spacing: { after: 120, line: 276 }, ...o });
}
// **negrita** dentro del texto
function ricos(texto, base = {}) {
  return texto.split(/(\*\*[^*]+\*\*)/).filter(Boolean).map(s =>
    s.startsWith('**') ? t(s.slice(2, -2), { ...base, bold: true }) : t(s, base));
}
const h1 = (s) => new Paragraph({ heading: HeadingLevel.HEADING_1, children: [t(s)] });
const h2 = (s) => new Paragraph({ heading: HeadingLevel.HEADING_2, children: [t(s)] });
const h3 = (s) => new Paragraph({ heading: HeadingLevel.HEADING_3, children: [t(s)] });
const vin = (s) => new Paragraph({ numbering: { reference: 'vinetas', level: 0 }, children: ricos(s), spacing: { after: 60 } });
const num = (s, ref) => new Paragraph({ numbering: { reference: ref, level: 0 }, children: ricos(s), spacing: { after: 60 } });
const salto = () => new Paragraph({ children: [new PageBreak()] });
const nota = (s) => p(ricos(s, { italics: true, color: '595959', size: 20 }));

let contadorListas = 0;
const listasNumeradas = [];
function numerada(items) {
  const ref = 'num' + (++contadorListas);
  listasNumeradas.push(ref);
  return items.map(i => num(i, ref));
}

const borde = { style: BorderStyle.SINGLE, size: 4, color: 'BFBFBF' };
const bordes = { top: borde, bottom: borde, left: borde, right: borde };
function celda(texto, ancho, o = {}) {
  const lineas = String(texto ?? '').split('\n');
  return new TableCell({
    borders: bordes,
    width: { size: ancho, type: WidthType.DXA },
    shading: o.fondo ? { fill: o.fondo, type: ShadingType.CLEAR, color: 'auto' } : undefined,
    margins: { top: 60, bottom: 60, left: 100, right: 100 },
    verticalAlign: VerticalAlign.TOP,
    children: lineas.map(l => new Paragraph({ children: ricos(l, { size: 18, bold: o.negrita, color: o.color }), spacing: { after: 20 } })),
  });
}
function tabla(encabezados, filas, anchos) {
  const total = anchos.reduce((a, b) => a + b, 0);
  return new Table({
    width: { size: total, type: WidthType.DXA },
    columnWidths: anchos,
    rows: [
      new TableRow({ tableHeader: true, children: encabezados.map((e, i) => celda(e, anchos[i], { fondo: AZUL, negrita: true, color: 'FFFFFF' })) }),
      ...filas.map((f, n) => new TableRow({ children: f.map((c, i) => celda(c, anchos[i], { fondo: n % 2 ? GRIS : undefined })) })),
    ],
  });
}
// tabla de dos columnas "campo: valor"
function ficha(pares, anchos = [2200, 7160]) {
  return new Table({
    width: { size: ANCHO, type: WidthType.DXA }, columnWidths: anchos,
    rows: pares.map(([k, v]) => new TableRow({ children: [celda(k, anchos[0], { fondo: AZUL_CLARO, negrita: true }), celda(v, anchos[1])] })),
  });
}
const espacio = () => new Paragraph({ children: [], spacing: { after: 60 } });

function imagen(nombre, ancho = 624, titulo) {
  const archivo = path.join(__dirname, 'diagramas', nombre + '.png');
  const buf = fs.readFileSync(archivo);
  const w = buf.readUInt32BE(16), hh = buf.readUInt32BE(20);
  let ancho2 = ancho, alto = Math.round(ancho * hh / w);
  if (alto > 820) { alto = 820; ancho2 = Math.round(820 * w / hh); }
  const out = [new Paragraph({ alignment: AlignmentType.CENTER, children: [new ImageRun({ type: 'png', data: buf, transformation: { width: ancho2, height: alto },
    altText: { title: titulo || nombre, description: titulo || nombre, name: nombre } })] })];
  if (titulo) out.push(new Paragraph({ alignment: AlignmentType.CENTER, spacing: { after: 200 }, children: [t(titulo, { italics: true, size: 18, color: '595959' })] }));
  return out;
}

function portada(titulo, subtitulo, estandar) {
  return [
    new Paragraph({ spacing: { before: 2400 }, children: [] }),
    new Paragraph({ children: [t(P.nombre.toUpperCase(), { bold: true, size: 28, color: AZUL })] }),
    new Paragraph({ border: { bottom: { style: BorderStyle.SINGLE, size: 12, color: AZUL, space: 4 } }, spacing: { after: 240 }, children: [t(titulo, { bold: true, size: 52 })] }),
    new Paragraph({ spacing: { after: 600 }, children: [t(subtitulo, { size: 26, color: '595959' })] }),
    ficha([
      ['Proyecto', P.nombre], ['Área', P.area], ['Responsable', `${P.responsable}\n${P.cargo}`], ['Líder del área', `${P.lider}\n${P.cargoLider}`],
      ['Versión', P.version], ['Fecha', P.fecha], ['Estado', P.estado], ['Estándar de referencia', estandar],
    ], [2600, 6760]),
    salto(),
    h1('Control de versiones'),
    tabla(['Versión', 'Fecha', 'Autor', 'Descripción del cambio'], [['1.0', P.fecha, P.responsable, 'Versión inicial'], [P.version, P.fecha, P.responsable, 'Respuestas a las decisiones pendientes P-1 a P-9; excepciones del día, desconexiones, exportes de alertas y tarjeta más legible; sin despliegue en esta fase (entorno de pruebas); inicio de sesión con Microsoft a futuro.'], ['1.2', P.fecha, P.responsable, 'Respuestas P-10 a P-12: planta del día por inicios de sesión, desconexión de más de 30 minutos como notificación en la aplicación con revisión del analista, excepciones solo por día con apartado para desactivarlas.']], [1000, 1300, 3200, 3860]),
    espacio(),
    h1('Convenciones'),
    vin('**[POR CONFIRMAR]**: dato que falta confirmar con el área; no se ha supuesto ningún valor.'),
    vin('**[PROPUESTA]** o estado **Propuesto**: decisión sugerida por el equipo técnico que el responsable debe validar.'),
    vin('**Prioridad MoSCoW**: M = debe, S = debería, C = podría, W = no en esta fase.'),
    salto(),
    h1('Contenido'),
    new TableOfContents('Contenido', { hyperlink: true, headingStyleRange: '1-3' }),
    salto(),
  ];
}

function documento(archivo, titulo, subtitulo, estandar, cuerpo, apaisado = false) {
  const numbering = {
    config: [
      { reference: 'vinetas', levels: [{ level: 0, format: LevelFormat.BULLET, text: '•', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 720, hanging: 360 } } } }] },
      ...listasNumeradas.map(ref => ({ reference: ref, levels: [{ level: 0, format: LevelFormat.DECIMAL, text: '%1.', alignment: AlignmentType.LEFT, style: { paragraph: { indent: { left: 720, hanging: 360 } } } }] })),
    ],
  };
  const doc = new Document({
    creator: P.responsable, title: `${P.nombre} — ${titulo}`, description: subtitulo,
    features: { updateFields: true },
    styles: {
      default: { document: { run: { font: 'Arial', size: 21 } } },
      paragraphStyles: [
        { id: 'Heading1', name: 'Heading 1', basedOn: 'Normal', next: 'Normal', quickFormat: true, run: { font: 'Arial', size: 32, bold: true, color: AZUL }, paragraph: { spacing: { before: 360, after: 160 }, keepNext: true, outlineLevel: 0 } },
        { id: 'Heading2', name: 'Heading 2', basedOn: 'Normal', next: 'Normal', quickFormat: true, run: { font: 'Arial', size: 26, bold: true, color: '2E75B6' }, paragraph: { spacing: { before: 280, after: 120 }, keepNext: true, outlineLevel: 1 } },
        { id: 'Heading3', name: 'Heading 3', basedOn: 'Normal', next: 'Normal', quickFormat: true, run: { font: 'Arial', size: 22, bold: true, color: '404040' }, paragraph: { spacing: { before: 200, after: 100 }, keepNext: true, outlineLevel: 2 } },
      ],
    },
    numbering,
    sections: [{
      properties: { page: { size: { width: 12240, height: 15840 }, margin: { top: 1440, bottom: 1440, left: 1440, right: 1440 } } },
      headers: { default: new Header({ children: [new Paragraph({ alignment: AlignmentType.RIGHT, children: [t(`${P.nombre} · ${titulo}`, { size: 16, color: '808080' })] })] }) },
      footers: { default: new Footer({ children: [new Paragraph({ alignment: AlignmentType.CENTER, children: [t('Página ', { size: 16, color: '808080' }), new TextRun({ children: [PageNumber.CURRENT], size: 16, color: '808080' }), t(' de ', { size: 16, color: '808080' }), new TextRun({ children: [PageNumber.TOTAL_PAGES], size: 16, color: '808080' })] })] }) },
      children: [...portada(titulo, subtitulo, estandar), ...cuerpo],
    }],
  });
  return Packer.toBuffer(doc).then(b => fs.writeFileSync(path.join(OUT, archivo), b));
}

const reqFila = (r) => [r[0], r[1], r[2], r[3], r[4] === 'A' ? 'Acordado' : 'Propuesto'];
const ANCHOS_REQ = [1250, 1250, 5110, 600, 1150];

// =====================================================================================
// 1. VISIÓN
function vision() {
  return [
    h1('1. Introducción'),
    h2('1.1 Propósito del documento'),
    p('Este documento explica por qué existe Covinoc Wolkvox Manager, qué problema resuelve, para quién es, qué alcance tiene y cómo se medirá su éxito. Es la base de la Especificación de requisitos, los Casos de uso e historias de usuario, la Arquitectura y el Plan de pruebas.'),
    h2('1.2 Resumen del proyecto'),
    p('Covinoc Wolkvox Manager es una aplicación web interna para el área de Workforce de Covinoc. Reúne en un solo lugar las tareas operativas que el área realiza sobre la plataforma de contact center **Wolkvox**: se registran las **operaciones** (cada una con su servidor y token de Wolkvox), dentro de cada operación sus **campañas**, y se trabaja por **apartados**: alertas de tiempos de agentes a Microsoft Teams, exportes de campañas y, en fases posteriores, cargue de listas, métricas de marcación y gestión de campañas preview.'),

    h1('2. Contexto'),
    p('Covinoc opera su contact center sobre Wolkvox. Hay aproximadamente **10 operaciones**, cada una con su propio servidor y su token de acceso a la API de Wolkvox. Dentro de cada operación existen varias **campañas** de marcación (preview o predictivas); hay operaciones con **8 o 9 campañas**.'),
    p('Las operaciones se agrupan en tres divisiones: **ASSET**, **ACTIVITY** y **SEP**. En la empresa una división es algo más amplio; para esta aplicación se maneja como un grupo de operaciones.'),
    p('El área de **Workforce** (analistas y auxiliares) es responsable de:'),
    vin('Cargar en Wolkvox las listas que envía otra área de la compañía.'),
    vin('Hacer seguimiento a cómo avanza cada campaña: velocidades de llamada, pausar y reanudar listas.'),
    vin('Ejecutar la estrategia de marcación del día, en la que se sacan varias listas con distintos focos y horarios.'),
    vin('Vigilar los tiempos de los agentes en sus estados (por ejemplo, pausas largas) y avisar a los coordinadores.'),
    vin('Vigilar que los agentes no se desconecten de Wolkvox durante su jornada para no recibir llamadas.'),
    vin('Descargar los exportes de las campañas, que van a una carpeta de SharePoint de donde el área de **Analítica** los toma para sacar sus métricas y estudiar los métodos de marcación.'),

    h1('3. Planteamiento del problema'),
    h2('3.1 Vigilancia manual de tiempos de los agentes'),
    p('El analista de Workforce revisa los tiempos de los agentes en Wolkvox y, cuando ve un tiempo alto, lo notifica **a mano** en el grupo de Teams de la operación. Esto depende de que alguien esté mirando en el momento justo, consume tiempo del analista y no deja un registro consolidado de lo alertado en el día.'),
    p('Además, cada día hay **casos especiales** que ya se conocen (por ejemplo, un agente autorizado a estar 2 horas en una pausa cuyo límite es de 10 minutos, o un agente que salió temprano); sin una forma de registrarlos, se seguiría avisando una y otra vez algo que ya se sabe. Tampoco hay un aviso cuando un agente **se desconecta** del aplicativo para no recibir llamadas.'),
    h2('3.2 Exportes manuales de campañas'),
    p('Los exportes se hacen **a mano, uno por uno**, normalmente al final del día cuando la operación ya está parada:'),
    ...numerada([
      'Se descarga el exporte de cada campaña desde Wolkvox Manager. El archivo llega con un nombre del tipo **preview-<nombre campaña>-<ddMMaaaa>-<hora>** en formato **.csv**.',
      'Se renombra: se quita la hora y se agrega el **ID de la campaña** al inicio, seguido de un guion. Analítica necesita ese nombre para encontrar los archivos.',
      'Se cambia el tipo de archivo a **Excel**.',
    ]),
    p('En operaciones con 8 o 9 campañas el proceso es largo y propenso a errores humanos: olvidar descargar una campaña, nombrar mal un archivo o no cambiarle el tipo. El trabajo se reparte entre varias personas del área y a cada una le toma **cerca de media hora al día**.'),
    h2('3.3 Enunciado del problema'),
    ficha([
      ['El problema de', 'la vigilancia manual de tiempos y desconexiones de los agentes, sin manejo de excepciones, y la descarga, renombrado y conversión manual de los exportes de campañas'],
      ['afecta a', 'los analistas y auxiliares del área de Workforce, a los coordinadores (avisos tardíos) y al área de Analítica (archivos mal nombrados o faltantes)'],
      ['cuyo impacto es', 'tiempo dedicado a tareas repetitivas, riesgo de errores y menos tiempo para tareas de más impacto como la estrategia de marcación y el manejo de troncales'],
      ['una solución exitosa', 'automatiza las alertas a Teams (con excepciones del día y desconexiones) y genera los exportes con un botón, ya en Excel y con el nombre estándar, en una aplicación organizada por operaciones, campañas y apartados que pueda crecer con nuevas tareas'],
    ]),

    h1('4. Objetivos'),
    h2('4.1 Objetivo general'),
    p('Desarrollar una aplicación web que reúna las tareas operativas del área de Workforce sobre Wolkvox, organizada por operaciones, campañas y apartados, para reducir los errores manuales y el tiempo dedicado a tareas repetitivas.'),
    h2('4.2 Objetivos específicos'),
    tabla(['ID', 'Objetivo específico'], [
      ['OBJ-1', 'Administrar las operaciones de Wolkvox (servidor y token) agrupadas por división y, dentro de cada una, sus campañas, validadas contra Wolkvox.'],
      ['OBJ-2', 'Automatizar las alertas de tiempos y de desconexiones de los agentes a los coordinadores en Microsoft Teams, filtradas por skills, con reglas configurables, excepciones del día y una tarjeta clara y personalizable.'],
      ['OBJ-3', 'Generar con un botón los exportes de las campañas en Excel y con el nombre estándar <ID>-<tipo>-<nombre>-<ddMMaaaa>.'],
      ['OBJ-4', 'Construir la aplicación por apartados independientes para agregar, en fases posteriores, el cargue de listas, las métricas de marcación y la gestión preview sin afectar lo existente.'],
    ], [1100, 8260]),

    h1('5. Interesados y usuarios'),
    h2('5.1 Interesados'),
    tabla(['Interesado', 'Rol frente al proyecto', 'Interés principal'], [
      [P.responsable, 'Responsable y desarrollador. ' + P.cargo + '.', 'Entregar una herramienta útil que reduzca el trabajo manual del área.'],
      ['Analistas de Workforce', 'Usuarios principales', 'Menos tareas repetitivas y menos errores.'],
      ['Auxiliares de Workforce', 'Usuarios principales', 'Sacar exportes y hacer seguimiento con rapidez.'],
      [`${P.lider} — ${P.cargoLider}`, 'Líder del área; patrocinadora y aprobadora del proyecto', 'Productividad del área.'],
      ['Coordinadores de las operaciones', 'Reciben las alertas en Teams (no usan la aplicación)', 'Enterarse a tiempo cuando un agente excede un tiempo.'],
      ['Área de Analítica', 'Consume los exportes desde SharePoint (no usa la aplicación)', 'Exportes completos, en Excel y con nombre estándar.'],
      ['Área que envía las listas', 'Proveedor de las listas (no usa la aplicación)', 'Relevante cuando exista el cargue de listas.'],
      ['Área de TI / infraestructura', 'Participa cuando se despliegue en un servidor de la empresa (fase posterior)', 'Seguridad y operación del servidor.'],
    ], [2700, 3300, 3360]),
    h2('5.2 Perfiles de usuario'),
    tabla(['Usuario', 'Descripción', 'Rol en la aplicación'], [
      ['Analista de Workforce', 'Configura operaciones, campañas, alertas y excepciones; saca exportes.', 'Analista (OPERADOR): todos los permisos menos crear usuarios'],
      ['Auxiliar de Workforce', 'Saca exportes y hace seguimiento.', 'Analista (OPERADOR): los mismos permisos que el analista'],
      ['Administrador', 'Usuario maestro definido en el archivo .env; es el único que crea y administra usuarios.', 'Administrador (ADMIN)'],
    ], [2400, 4160, 2800]),
    p('En esta fase todos los usuarios ven todas las operaciones; restringir operaciones o apartados por usuario queda fuera del alcance.'),

    h1('6. Descripción de la solución'),
    p('La aplicación se organiza en tres niveles, como se ve en el mapa de pantallas:'),
    vin('**Panel de operaciones:** todas las operaciones agrupadas por división. Desde aquí se crean (nombre, división, vehículo, servidor y token, con prueba de conexión).'),
    vin('**Operación:** sus campañas registradas (agregadas eligiéndolas de la lista de Wolkvox o escribiendo su ID) y sus apartados.'),
    vin('**Apartados:** módulos de trabajo independientes. En la primera fase: Alertas a Teams y Exportes; Cargue de listas aparece reservado.'),
    ...imagen('10-mapa-pantallas', 600, 'Figura 1. Mapa de pantallas'),
    h2('6.1 Apartado Alertas a Teams'),
    p('Cada cierto número de minutos, en horas fijas, consulta en Wolkvox el estado de los agentes de la operación, los cruza con la **planta activa** (agente → coordinador → skills, leída de la base analítica de la división), filtra por las **skills** elegidas, evalúa las **reglas de tiempo** aplicando las **excepciones del día** y envía a Teams una **tarjeta** limpia y personalizable que menciona solo al coordinador de cada agente. Las alertas y desconexiones se acumulan en el día y se pueden exportar a Excel por día o por rango de fechas. Incluye tres **perfiles** de configuración y un editor de la tarjeta. Además arma la **planta del día** con los agentes que inician sesión en Wolkvox y, si uno pasa más de 30 minutos **desconectado**, crea una **notificación en la aplicación**: el analista revisa el caso y decide si aprueba una excepción o lo reporta a Teams. Nada de desconexiones se envía a Teams sin esa aceptación.'),
    h2('6.2 Apartado Exportes'),
    p('Cada campaña registrada tiene un botón **Exportar**. La aplicación pide el exporte a Wolkvox, lo convierte a **Excel** y lo entrega con el nombre **<ID campaña>-<tipo>-<nombre campaña>-<ddMMaaaa>.xlsx** (ejemplos: 1021-preview-Cobranza Norte-20122026.xlsx y 1034-predictive-Recaudo Sur-20122026.xlsx). Hay un botón **Exportar** por campaña y uno **Exportar todas** por operación. El archivo se descarga solo en el equipo de quien lo pide. Avisa si el exporte puede estar incompleto y muestra qué campañas ya se exportaron en el día. El exporte es **semiautomático**: se genera solo cuando el usuario lo pide, porque una campaña puede reactivarse durante el día.'),

    h1('7. Alcance'),
    h2('7.1 Fase 1 (alcance de este proyecto)'),
    ...numerada([
      'Acceso: inicio de sesión local (usuario maestro del .env y usuarios creados por él), roles y auditoría.',
      'Panel de operaciones por división; creación, edición, eliminación y prueba de conexión.',
      'Campañas de cada operación: agregar desde la lista de Wolkvox o por ID, quitar.',
      'Apartado Alertas a Teams completo, con excepciones del día, desconexiones, exportes de alertas y tarjeta mejorada.',
      'Apartado Exportes (Exportar y Exportar todas).',
      'Cliente único de Wolkvox por operación que respeta los límites de la API.',
      'Lugar reservado para el apartado Cargue de listas.',
      'Ejecución y verificación completa en un entorno de pruebas (sin despliegue en esta fase).',
    ]),
    h2('7.2 Hoja de ruta (fases posteriores)'),
    tabla(['Apartado o mejora', 'Lo que se sabe hoy'], [
      ['Cargue de listas a campañas', 'En espera. Mientras se define cómo cargar listas grandes, solo se aceptarán bases de menos de 10.000 registros (límite de Wolkvox por envío).'],
      ['Métricas de marcación (barrido por campaña)', 'Wolkvox ofrece un reporte en tiempo real por campaña (penetración, contactabilidad, hits, llamadas por minuto) y 10 reportes históricos de campaña.'],
      ['Gestión preview por agente', 'Registro detallado de lo que gestionó cada agente en las campañas preview.'],
      ['Control de campañas', 'El área pausa y reanuda listas y ajusta velocidades; la API de Wolkvox permite iniciar, parar y cambiar la velocidad.'],
      ['Despliegue en un servidor de la empresa', 'Cuando la aplicación esté verificada al 100 % en el entorno de pruebas, con acceso solo del área de Workforce.'],
      ['Inicio de sesión con Microsoft (Entra ID)', 'Con cuentas de la empresa, cuando la aplicación esté consolidada y desplegada.'],
      ['Guardado automático de exportes', 'Dejar los exportes en una carpeta compartida o subirlos a SharePoint de forma automática.'],
    ], [3000, 6360]),
    h2('7.3 Fuera de alcance'),
    vin('Exporte automático al finalizar una campaña.'),
    vin('Despliegue en servidor, inicio de sesión con Microsoft y guardado automático de exportes (en esta fase; ver hoja de ruta).'),
    vin('Escribir en la base analítica de la empresa.'),
    vin('Permisos por operación o por apartado.'),
    vin('Vistas para el área de Analítica.'),
    vin('Crear, editar o borrar campañas dentro de Wolkvox: la aplicación trabaja sobre campañas existentes.'),

    h1('8. Restricciones, supuestos y dependencias'),
    h2('8.1 Restricciones'),
    tabla(['ID', 'Restricción'], [
      ['R-1', 'Límites de la API de Wolkvox: 2 peticiones simultáneas por token; hasta 60.000 registros por descarga y 10.000 por carga; 60 segundos por petición; 31 días por consulta; tope diario de licencias × 1000 consultas.'],
      ['R-2', 'En esta fase no hay despliegue: la aplicación se ejecuta en un entorno de pruebas (equipo del responsable) y debe verificarse al 100 %. Su base interna es H2 local.'],
      ['R-3', 'La planta activa de las divisiones solo se lee de la base analítica; nunca se escribe en ella.'],
      ['R-4', `Proyecto de pasantía con un solo desarrollador, ${P.pasantia}.`],
      ['R-5', 'Tecnología: Java 21, Quarkus 3, H2 y página web en JavaScript (ver Arquitectura).'],
      ['R-6', 'Solo el usuario maestro del .env crea usuarios.'],
    ], [900, 8460]),
    h2('8.2 Supuestos'),
    vin('El exporte por API (campaign_15) entrega la misma información que la exportación manual del Manager, como indica la documentación oficial de Wolkvox.'),
    vin('El token de cada operación tiene permiso para consultar agentes, skills y campañas y para exportarlas.'),
    vin('Los coordinadores tienen correo corporativo para ser mencionados en Teams.'),
    h2('8.3 Dependencias'),
    vin('API de Wolkvox de cada operación.'),
    vin('Microsoft Teams (flujos de Power Automate o webhooks) para las tarjetas.'),
    vin('Base analítica de la empresa (esquema control_operativo) para la planta activa.'),
    vin('Revisión de las notificaciones de desconexión por parte de los analistas.'),

    h1('9. Criterios de éxito'),
    tabla(['ID', 'Criterio', 'Cómo se mide'], [
      ['CE-1', 'Menos tiempo en sacar los exportes de una operación', 'Línea base: cerca de 30 minutos por persona al día. Meta: un botón por operación. Se compara durante el piloto.'],
      ['CE-2', 'Cero exportes mal nombrados o en formato equivocado', 'Revisión de los archivos generados durante el piloto.'],
      ['CE-3', 'Ninguna campaña olvidada al cierre del día', 'La aplicación muestra qué campañas tienen exporte del día.'],
      ['CE-4', 'Alertas a tiempo sin vigilancia manual', 'Durante el piloto los coordinadores reciben las alertas a las horas programadas.'],
      ['CE-6', 'Sin avisos repetidos de casos ya conocidos', 'Durante el piloto ninguna alerta corresponde a un agente con excepción activa.'],
      ['CE-5', 'El área dedica menos tiempo a tareas repetitivas', 'Opinión de analistas y auxiliares al cierre del piloto. [POR CONFIRMAR: forma de medición]'],
    ], [900, 3600, 4860]),

    h1('10. Riesgos'),
    tabla(['ID', 'Riesgo', 'Impacto', 'Prob.', 'Mitigación'], D.RIESGOS, [700, 3200, 900, 900, 3660]),

    h1('11. Glosario'),
    tabla(['Término', 'Significado'], [
      ['Operación', 'Conjunto de Wolkvox con su propio servidor y token; contiene campañas, skills y agentes.'],
      ['División', 'Grupo de operaciones: ASSET, ACTIVITY o SEP.'],
      ['Campaña', 'Campaña de marcación de Wolkvox dentro de una operación, identificada por su ID; preview o predictiva.'],
      ['Apartado', 'Módulo de trabajo dentro de una operación (Alertas, Exportes, Cargue…).'],
      ['Exporte', 'Archivo con todos los registros de una campaña, gestionados y no gestionados.'],
      ['Planta activa', 'Agentes de la operación con su coordinador y skills.'],
      ['Skill', 'Grupo de atención de Wolkvox al que pertenece un agente.'],
      ['Vehículo', 'Valor de la tabla de planta de la división que indica a qué operación pertenece una persona.'],
      ['Token', 'Credencial de la API de Wolkvox de una operación.'],
      ['Regla de tiempo', 'Límite de minutos para un estado del agente o para una métrica acumulada del día.'],
      ['Perfil de alertas', 'Conjunto guardado de reglas, skills y envío a Teams que se aplica con un clic.'],
      ['Excepción del día', 'Permiso para un agente (límite ampliado o exclusión) que vale solo el día en que se crea y evita alertas de algo ya conocido.'],
      ['Planta del día', 'Agentes que iniciaron sesión en Wolkvox ese día en la operación; se usa para las desconexiones.'],
      ['Notificación', 'Aviso dentro de la aplicación que espera la decisión de un analista (por ejemplo, una desconexión larga).'],
      ['Desconexión', 'Momento en que un agente de la planta del día está desconectado de Wolkvox; si pasa de 30 minutos genera una notificación.'],
      ['Workforce', 'Área que planea y controla la operación del contact center.'],
    ], [2000, 7360]),
  ];
}

// =====================================================================================
// 2. SRS
function srs() {
  const grupos = (lista, modulo) => lista.filter(r => r[1] === modulo).map(reqFila);
  const seccion = (n, titulo, modulo, intro) => [h2(`${n} ${titulo}`), ...(intro ? [p(intro)] : []),
    tabla(['ID', 'Módulo', 'Requisito', 'Prio.', 'Estado'], grupos(D.REQUISITOS, modulo), ANCHOS_REQ), espacio()];
  return [
    h1('1. Introducción'),
    h2('1.1 Propósito'),
    p('Esta especificación define qué debe hacer Covinoc Wolkvox Manager en su Fase 1 y qué condiciones de calidad debe cumplir. Sigue la estructura de ISO/IEC/IEEE 29148:2018. El porqué del proyecto está en el Documento de visión.'),
    h2('1.2 Alcance'),
    p('Se especifican en detalle: acceso y usuarios, operaciones, campañas, navegación por apartados, apartado Alertas a Teams y apartado Exportes. Del Cargue de listas solo se registran las restricciones ya acordadas. Los demás apartados de la hoja de ruta se especificarán en su fase.'),
    h2('1.3 Definiciones'),
    p('Ver el glosario del Documento de visión. **Prioridad**: M (debe), S (debería), C (podría), W (no en esta fase). **Estado**: Acordado (definido con el responsable) o Propuesto (sugerido por el equipo técnico, pendiente de validar).'),
    h2('1.4 Referencias'),
    vin('Documento de visión del proyecto.'),
    vin('Colección oficial de Postman "wolkvox APIs (ES)" y portal developers.wolkvox.com.'),
    vin('ISO/IEC/IEEE 29148:2018 — Requirements engineering.'),

    h1('2. Descripción general'),
    h2('2.1 Perspectiva del producto'),
    p('Aplicación web interna, autónoma, que se integra con la API de Wolkvox de cada operación, con Microsoft Teams y con la base analítica de la empresa (solo lectura). La integración con Microsoft Entra ID queda a futuro.'),
    ...imagen('01-contexto', 560, 'Figura 1. Diagrama de contexto'),
    h2('2.2 Funciones del producto'),
    ...numerada(['Administrar operaciones agrupadas por división.', 'Administrar las campañas de cada operación.', 'Configurar y ejecutar alertas de tiempos y desconexiones a Teams, con excepciones del día.', 'Generar exportes de campañas en Excel con el nombre estándar.', 'Administrar usuarios, acceso y auditoría.']),
    h2('2.3 Clases de usuario'),
    tabla(['Clase', 'Frecuencia de uso', 'Funciones que usa'], [
      ['Analista de Workforce', 'Diaria', 'Todo menos usuarios'],
      ['Auxiliar de Workforce', 'Diaria (exportes al cierre del día)', 'Todo menos usuarios'],
      ['Administrador (usuario maestro del .env)', 'Ocasional', 'Usuarios'],
    ], [2600, 2600, 4160]),
    h2('2.4 Entorno de operación'),
    p('En esta fase, entorno de pruebas: el equipo del responsable, con Java 21, accedido por navegador. Base interna H2 local; base analítica de la empresa solo para lectura. El despliegue en un servidor de la empresa queda para una fase posterior.'),
    h2('2.5 Restricciones de diseño'),
    vin('Respetar los límites de la API de Wolkvox (2 peticiones simultáneas por token, 60.000 registros por descarga, 10.000 por carga, 60 s por petición).'),
    vin('La base analítica es de solo lectura.'),
    vin('Los exportes contienen datos personales de clientes.'),

    h1('3. Requisitos funcionales'),
    ...seccion('3.1', 'Operaciones', 'Operaciones'),
    ...seccion('3.2', 'Campañas', 'Campañas'),
    ...seccion('3.3', 'Navegación por apartados', 'Navegación'),
    ...seccion('3.4', 'Apartado Alertas a Teams', 'Alertas a Teams'),
    ...seccion('3.5', 'Apartado Exportes', 'Exportes', 'Nombre del archivo: el ID de la campaña, un guion y el nombre con el que Wolkvox entrega su exporte, sin la hora: **<ID campaña>-<tipo>-<nombre campaña>-<ddMMaaaa>.xlsx**.'),
    ...seccion('3.6', 'Cargue de listas (fase posterior)', 'Cargue de listas'),
    ...seccion('3.7', 'Usuarios y acceso', 'Usuarios y acceso'),

    h1('4. Requisitos no funcionales'),
    tabla(['ID', 'Categoría', 'Requisito', 'Prio.', 'Estado'], D.RNF.map(reqFila), ANCHOS_REQ),

    h1('5. Requisitos de datos'),
    tabla(['ID', 'Entidad', 'Datos'], [
      ['RD-01', 'Operación', 'Nombre (único), división, vehículo, servidor, token cifrado; quién y cuándo la creó o actualizó.'],
      ['RD-02', 'Campaña', 'Operación, ID de Wolkvox, nombre, tipo, skill, fecha de la última consulta a Wolkvox; quién la agregó y cuándo.'],
      ['RD-03', 'Configuración de alertas', 'Una por operación (0..1): activa, periodicidad, enlace de Teams cifrado, envío a Teams, origen de la planta, plantilla de la tarjeta, perfil activo; más reglas, skills, perfiles, planta (Excel), reportes, alertas del día y turnos.'],
      ['RD-06', 'Excepción del día', 'Operación, día, agente, tipo, regla (si aplica), nuevo límite, motivo, quién la creó y cuándo, activa sí/no, quién la desactivó y cuándo, desconexión de origen (si aplica).'],
      ['RD-07', 'Desconexión', 'Operación, día, agente, coordinador, desconectado desde, reconectado a las (si vuelve), duración, estado (pendiente, excepción aprobada, reportada), quién decidió y cuándo.'],
      ['RD-04', 'Registro de exporte', 'Campaña, usuario, fecha y hora, registros recibidos, total informado por Wolkvox, nombre del archivo y resultado (COMPLETO, INCOMPLETO, ERROR). No guarda el contenido.'],
      ['RD-05', 'Usuario', 'Usuario, nombre, rol, activo, clave (hash PBKDF2), clave temporal sí/no.'],
    ], [900, 2000, 6460]),
    p('El modelo de datos completo está en el documento de Arquitectura.'),

    h1('6. Requisitos de interfaces externas'),
    tabla(['ID', 'Sistema / consulta', 'Uso'], [
      ['RIE-01', 'Wolkvox information.php?api=campaigns (&campaign=<ID>)', 'Listar y consultar campañas'],
      ['RIE-02', 'Wolkvox campaign.php?api=campaign_15&campaign_id=<ID>', 'Exporte de la campaña'],
      ['RIE-03', 'Wolkvox real_time.php?api=agents', 'Estado y tiempos de los agentes (alertas)'],
      ['RIE-04', 'Wolkvox information.php?api=agents y agents_in_skill', 'Cruce por documento y skills de los agentes'],
      ['RIE-05', 'Microsoft Teams / Power Automate (HTTPS)', 'Envío de tarjetas Adaptive Card'],
      ['RIE-06', 'Base analítica PostgreSQL (control_operativo)', 'Planta activa por división, solo lectura'],
      ['RIE-07', 'Wolkvox reports_manager.php?api=agent_7', 'Login – Logout de los agentes (confirmar desconexiones)'],
      ['RIE-09', 'Microsoft Entra ID (OpenID Connect) — a futuro', 'Inicio de sesión con cuentas de la empresa'],
      ['RIE-08', 'Interfaz de usuario web', 'Navegadores modernos (Edge, Chrome); modo claro y oscuro'],
    ], [1000, 4400, 3960]),

    h1('7. Decisiones y preguntas abiertas'),
    p('Respuestas recibidas del responsable y preguntas que siguen abiertas.'),
    tabla(['#', 'Pregunta', 'Respuesta', 'Estado', 'Afecta a'], D.PENDIENTES.map(x => [x[0], x[1], x[3] || '—', x[4], x[2]]), [650, 2900, 3510, 1000, 1300]),
  ];
}

// =====================================================================================
// 3. CASOS DE USO + HISTORIAS
function casosUso() {
  const fichas = D.CASOS_USO.flatMap(c => [
    h2(`${c.id} ${c.nombre}`),
    ficha([
      ['Actor principal', c.actor], ['Objetivo', c.objetivo], ['Precondiciones', c.pre],
      ['Flujo principal', c.flujo.map((s, i) => `${i + 1}. ${s}`).join('\n')],
      ['Flujos alternos', c.alternos.join('\n')], ['Postcondiciones', c.post], ['Requisitos', c.req],
    ]),
    espacio(),
  ]);
  const epicas = [...new Set(D.HISTORIAS.map(h => h[1]))];
  const historias = epicas.flatMap(e => [
    h2(e),
    ...D.HISTORIAS.filter(h => h[1] === e).flatMap(h => [
      h3(`${h[0]} — ${h[3].charAt(0).toUpperCase() + h[3].slice(1)}`),
      p([t('Como ', { italics: true }), t(h[2], { bold: true }), t(' quiero ', { italics: true }), t(h[3]), t(' para ', { italics: true }), t(h[4] + '.')]),
      ficha([
        ['Prioridad', h[5] + (h[6] === 'P' ? ' · Propuesta' : '')],
        ['Criterios de aceptación', h[7].map((c, i) => `${i + 1}. ${c}`).join('\n')],
        ['Requisitos', h[8]],
        ['Estimación', '[POR CONFIRMAR en la planeación]'],
      ]),
      espacio(),
    ]),
  ]);
  return [
    h1('1. Introducción'),
    p('Este documento describe cómo interactúan los usuarios y los sistemas externos con Covinoc Wolkvox Manager, mediante casos de uso (UML, plantilla de Cockburn) e historias de usuario (formato Connextra con criterios de aceptación Dado/Cuando/Entonces).'),
    h1('2. Actores'),
    tabla(['Actor', 'Tipo', 'Descripción'], [
      ['Usuario de Workforce', 'Principal (persona)', 'Analista o auxiliar de Workforce: todos los permisos menos usuarios.'],
      ['Administrador', 'Principal (persona)', 'Usuario maestro del archivo .env; es el único que administra usuarios.'],
      ['Programador de reportes', 'Principal (sistema)', 'Reloj interno que dispara los reportes automáticos de alertas y detecta las desconexiones (CU-08, CU-14).'],
      ['Wolkvox', 'Secundario (externo)', 'API de cada operación: agentes, skills, campañas y exportes. Participa en CU-03, CU-04, CU-05, CU-08, CU-10 y CU-14.'],
      ['Microsoft Teams', 'Secundario (externo)', 'Recibe las tarjetas de alertas y las desconexiones que el analista decide reportar (CU-07, CU-08, CU-14).'],
      ['Base analítica', 'Secundario (externo)', 'Planta activa de cada división, solo lectura (CU-07, CU-08).'],
      ['Coordinador', 'Interesado', 'No usa la aplicación; recibe en Teams las alertas de sus agentes.'],
    ], [2300, 2100, 4960]),
    h1('3. Diagrama de casos de uso'),
    ...imagen('04-casos-de-uso', 470, 'Figura 1. Diagrama general de casos de uso'),
    nota('Las líneas punteadas "incluye" representan la relación <<include>> de UML. Los sistemas externos que participa en cada caso se indican en la tabla de actores.'),
    salto(),
    h1('4. Especificación de casos de uso'),
    ...fichas,
    salto(),
    h1('5. Historias de usuario'),
    p('Las historias están agrupadas por épica. La prioridad sigue MoSCoW. La estimación se definirá en la planeación.'),
    tabla(['Épica', 'Historias', 'Fase'], [
      ['EP-1 Operaciones y campañas', 'HU-01 a HU-06', 'Fase 1'], ['EP-2 Exportes', 'HU-07 a HU-10', 'Fase 1'],
      ['EP-3 Alertas a Teams', 'HU-11 a HU-17, HU-20 a HU-23', 'Fase 1'], ['EP-4 Usuarios y acceso', 'HU-18', 'Fase 1'],
      ['EP-5 Cargue de listas', 'HU-19', 'Fase posterior'],
    ], [4000, 3000, 2360]),
    ...historias,
  ];
}

// =====================================================================================
// 4. ARQUITECTURA
function arquitectura() {
  return [
    h1('1. Introducción y objetivos'),
    p('Este documento describe la arquitectura de Covinoc Wolkvox Manager siguiendo el modelo C4 (contexto, contenedores, componentes) y la plantilla arc42, con las decisiones registradas como ADR (Architecture Decision Records).'),
    h2('1.1 Objetivos de calidad'),
    tabla(['Prioridad', 'Objetivo', 'Motivo'], [
      ['1', 'Modularidad', 'Agregar apartados (cargue, métricas, preview) sin tocar los existentes.'],
      ['2', 'Respeto a los límites de Wolkvox', 'No exceder 2 peticiones simultáneas por token ni el tope diario.'],
      ['3', 'Seguridad', 'Tokens, enlaces de Teams y datos personales de clientes.'],
      ['4', 'Facilidad de operación', 'Un solo desarrollador; hoy en un entorno de pruebas y luego en un servidor de la empresa.'],
    ], [1200, 3000, 5160]),

    h1('2. Restricciones'),
    vin('Java 21 y Quarkus 3; Hibernate ORM con Panache; Flyway; Apache POI para Excel.'),
    vin('Base interna H2 (modo PostgreSQL) en archivo local; base analítica PostgreSQL de la empresa solo lectura.'),
    vin('Sin despliegue en esta fase: entorno de pruebas.'),
    vin('Página web servida por la misma aplicación, en HTML y JavaScript sin compilación.'),
    vin('API de Wolkvox: 2 peticiones simultáneas por token, 60.000 registros por descarga, 60 s por petición.'),

    h1('3. Contexto del sistema (C4 nivel 1)'),
    ...imagen('01-contexto', 580, 'Figura 1. Diagrama de contexto'),

    h1('4. Contenedores (C4 nivel 2)'),
    ...imagen('02-contenedores', 580, 'Figura 2. Diagrama de contenedores'),
    tabla(['Contenedor', 'Tecnología', 'Responsabilidad'], [
      ['Página web', 'HTML + JavaScript (módulos ES), CSS', 'Interfaz: panel, operación, apartados; llama a la API REST.'],
      ['Aplicación Quarkus', 'Java 21, Quarkus 3, RESTEasy Reactive, Scheduler', 'API REST, lógica de negocio, programador de reportes, integración con Wolkvox, Teams y base analítica.'],
      ['Base interna', 'H2 en archivo local, Flyway', 'Operaciones, campañas, configuración de apartados, excepciones, desconexiones, reportes, exportes, turnos.'],
      ['Base analítica (externa)', 'PostgreSQL de la empresa', 'Planta activa por división; solo lectura.'],
      ['Archivos locales', 'Sistema de archivos', 'Logs, Excel de correos de coordinadores, .env con secretos.'],
    ], [2200, 3200, 3960]),

    h1('5. Componentes (C4 nivel 3)'),
    ...imagen('03-componentes', 600, 'Figura 3. Diagrama de componentes'),
    h2('5.1 Núcleo'),
    tabla(['Componente', 'Responsabilidad'], [
      ['Operaciones', 'Alta, edición, eliminación, validación (nombre único, servidor), cifrado del token, prueba de conexión.'],
      ['Campañas', 'Consulta de la lista de campañas de Wolkvox, alta por lista o por ID con validación, baja, actualización desde Wolkvox.'],
      ['Cliente Wolkvox', 'Único punto de salida hacia Wolkvox. Cola por token con máximo 2 peticiones simultáneas, tiempo máximo de espera, validación del destino (wv<servidor>.wolkvox.com), traducción de errores, contador diario.'],
      ['Seguridad', 'Usuarios y roles, sesión local (Entra ID a futuro), cifrado AES-256-GCM, anti-CSRF, auditoría.'],
      ['Registro de apartados', 'Cada apartado se registra con su clave, nombre, ruta de la página y estado (activo o próximamente); la pantalla de la operación los lista sin conocerlos de antemano.'],
    ], [2400, 6960]),
    h2('5.2 Apartado Alertas a Teams'),
    p('Subcomponentes: planta activa (base analítica / Excel), planta del día (inicios de sesión), skills, reglas, excepciones del día, detector de desconexiones, notificaciones, perfiles, tarjeta (motor de plantillas y Adaptive Card), servicio de reportes, acumulado del día, exportes de alertas, reportes por división, coordinadores, notificador de Teams y programador de turnos.'),
    h2('5.3 Apartado Exportes'),
    p('Subcomponentes: servicio de exportes (pide campaign_15 al cliente Wolkvox, verifica completitud), escritor de Excel en streaming, generador del nombre del archivo, empaquetador .zip (Exportar todas) y registro de exportes.'),
    h2('5.4 Estructura de paquetes propuesta'),
    tabla(['Paquete', 'Contenido'], [
      ['com.covinoc.wolkvox.nucleo.operacion', 'Operaciones'], ['com.covinoc.wolkvox.nucleo.campana', 'Campañas'],
      ['com.covinoc.wolkvox.nucleo.wolkvox', 'Cliente Wolkvox y su cola por token'], ['com.covinoc.wolkvox.nucleo.seguridad', 'Usuarios, sesión, cifrado, auditoría'],
      ['com.covinoc.wolkvox.apartados.alertas.*', 'planta, skills, reglas, perfiles, tarjeta, reporte, programador, notificacion'],
      ['com.covinoc.wolkvox.apartados.exportes', 'Exportes'], ['com.covinoc.wolkvox.comun', 'Excel, errores, utilidades, configuración'],
      ['resources/META-INF/resources/js/apartados/<apartado>/', 'Vistas de cada apartado en la página'],
    ], [4200, 5160]),

    h1('6. Vista de tiempo de ejecución'),
    h2('6.1 Agregar una campaña'),
    ...imagen('08-secuencia-campana', 600, 'Figura 4. Secuencia: agregar campaña'),
    h2('6.2 Exportar una campaña'),
    ...imagen('06-secuencia-exporte', 600, 'Figura 5. Secuencia: exportar una campaña'),
    h2('6.3 Estados de un exporte'),
    ...imagen('09-estados-exporte', 520, 'Figura 6. Diagrama de estados del exporte de una campaña en el día'),
    h2('6.4 Reporte de alertas'),
    ...imagen('07-secuencia-alertas', 600, 'Figura 7. Secuencia: reporte de alertas'),

    h1('7. Modelo de datos'),
    ...imagen('05-modelo-datos', 600, 'Figura 8. Modelo entidad-relación (entidades principales)'),
    p('Además, ligadas a la operación y propias del apartado de alertas: perfil_alertas (3 por operación), skill_operacion, skill_agente, asignacion_planta (planta cargada por Excel), reporte_alertas, alerta_dia, excepcion_agente, desconexion, notificacion y turno_ejecutado.'),

    h1('8. Vista de despliegue'),
    p('En esta fase no hay despliegue: la aplicación corre en un **entorno de pruebas** (el equipo del responsable) y se verifica al 100 %. El despliegue en un servidor de la empresa queda para una fase posterior.'),
    ...imagen('11-despliegue', 600, 'Figura 9. Entorno de pruebas actual'),
    tabla(['Elemento', 'Detalle'], [
      ['Empaquetado', 'mvn package → covinoc-wolkvox-manager-<versión>-runner.jar'],
      ['Ejecución', 'java -jar con Java 21 en el equipo de pruebas; se abre en el navegador (localhost)'],
      ['Configuración', 'Archivo .env: ALERTAS_CLAVE_MAESTRA, ALERTAS_ADMIN_USUARIO, ALERTAS_ADMIN_CLAVE y datos de la base analítica (usuario de solo lectura)'],
      ['Base interna', 'H2 en archivo local (carpeta datos/)'],
      ['Exportes', 'Se descargan en la carpeta de descargas del navegador de quien los pide'],
      ['Salud', '/q/health (sin sesión)'],
    ], [2200, 7160]),
    h2('8.1 Para el despliegue (fase posterior)'),
    vin('Servidor de la empresa con acceso solo del área de Workforce, detrás de HTTPS.'),
    vin('Inicio de sesión con Microsoft Entra ID.'),
    vin('Base interna en PostgreSQL (las migraciones ya son compatibles).'),
    vin('Guardado automático de exportes en una carpeta compartida o SharePoint.'),

    h1('9. Conceptos transversales'),
    vin('**Seguridad:** secretos cifrados con clave maestra externa; destinos permitidos (Wolkvox y Teams); anti-CSRF; cabeceras de seguridad; sesión cifrada; bloqueo por intentos.'),
    vin('**Errores:** mensajes claros para el usuario; los inesperados devuelven un código de referencia que se busca en el log.'),
    vin('**Logs y auditoría:** log general, de errores y de auditoría con rotación diaria; nunca se escriben tokens ni enlaces.'),
    vin('**Fechas:** zona horaria America/Bogota, configurable.'),
    vin('**Excel:** Apache POI; los archivos grandes se escriben en streaming.'),

    h1('10. Decisiones de arquitectura (ADR)'),
    ...D.ADR.flatMap(a => [h2(`${a[0]} ${a[1]}`), ficha([['Estado', 'Aceptada'], ['Decisión', a[2]], ['Motivo', a[3]], ['Consecuencias', a[4]]]), espacio()]),

    h1('11. Anexo: API de Wolkvox'),
    p('Fuente: colección oficial de Postman "wolkvox APIs (ES)". Todas las consultas usan https://wv{servidor}.wolkvox.com/api/v2/ y el encabezado wolkvox-token.'),
    h2('11.1 Límites'),
    tabla(['Límite', 'Valor'], [
      ['Peticiones simultáneas por token', '2'], ['Registros por descarga', '60.000'], ['Registros por carga', '10.000'],
      ['Días por consulta con fechas', '31'], ['Peso máximo del resultado', '256 MB'], ['Tiempo máximo por petición', '60 s'],
      ['Tope diario de consultas', 'Licencias × 1000'], ['Frecuencia sugerida de seguimiento', 'Cada 5 minutos'],
    ], [4680, 4680]),
    h2('11.2 Consultas usadas en la Fase 1'),
    tabla(['Método', 'Consulta', 'Uso'], [
      ['GET', 'information.php?api=campaigns[&campaign=<ID>]', 'Campañas: campaign_id, campaign_name, type_campaign, status, records, speed, dial_mode, skill_id, last_use…'],
      ['GET', 'campaign.php?api=campaign_15&campaign_id=<ID>', 'Exporte: total_records y records[] con datos del cliente, opt1–12, tel1–10, id_agent, resultado, fecha, códigos, comentarios, rellamadas…'],
      ['GET', 'real_time.php?api=agents', 'Alertas: estado y tiempos de los agentes'],
      ['GET', 'information.php?api=agents', 'Alertas: cruce por documento (ACTIVITY y SEP)'],
      ['GET', 'information.php?api=agents_in_skill&skill_id=<ID>', 'Alertas: agentes de cada skill'],
      ['GET', 'reports_manager.php?api=agent_7&date_ini=…&date_end=…', 'Desconexiones: Login – Logout de los agentes (confirmación)'],
    ], [900, 3900, 4560]),
    h2('11.3 Consultas para fases posteriores'),
    tabla(['Método', 'Consulta', 'Uso futuro'], [
      ['POST', 'campaign.php?api=add_record&type_campaign=preview|predictive&campaign_id=<ID>', 'Cargue de listas (máx. 10.000 por envío)'],
      ['DELETE', 'campaign.php?api=clear_campaign / remove_record', 'Vaciar campaña / borrar registro'],
      ['PUT', 'campaign.php?api=start | stop | speed', 'Control de campañas'],
      ['GET', 'real_time.php?api=campaigns', 'Métricas en tiempo real por campaña (penetración, hits, llamadas por minuto…)'],
      ['GET', 'reports_manager.php?api=campaign_1 … campaign_10', 'Reportes históricos de campañas'],
    ], [900, 4500, 3960]),
  ];
}

// =====================================================================================
// 5. PLAN DE PRUEBAS
function planPruebas() {
  const porNivel = (nivel) => D.PRUEBAS.filter(c => c[2] === nivel).map(c => [c[0], c[1], c[3], c[6], c[7]]);
  const anchos = [800, 2300, 1700, 3760, 800];
  const encab = ['ID', 'Caso de prueba', 'Requisitos', 'Resultado esperado', 'Prio.'];
  return [
    h1('1. Introducción'),
    p('Este plan define cómo se verificará que Covinoc Wolkvox Manager cumple sus requisitos en la Fase 1. Sigue la estructura de ISO/IEC/IEEE 29119-3. El detalle completo de cada caso (precondiciones y pasos) y la matriz de trazabilidad están en el libro de Excel que acompaña esta documentación.'),
    h2('1.1 Objetivos de las pruebas'),
    vin('Verificar cada requisito de prioridad M con al menos un caso de prueba.'),
    vin('Comprobar que el sistema respeta los límites de la API de Wolkvox.'),
    vin('Confirmar con usuarios reales que el proceso de exportes y las alertas cumplen su propósito (aceptación).'),
    h1('2. Alcance de las pruebas'),
    h2('2.1 Incluido'),
    vin('Operaciones, campañas, navegación por apartados, Alertas a Teams (con excepciones del día, desconexiones, exportes de alertas y tarjeta), Exportes, usuarios y acceso, requisitos no funcionales de seguridad, integración y rendimiento.'),
    h2('2.2 Excluido'),
    vin('Cargue de listas, métricas, gestión preview y control de campañas (fases posteriores).'),
    vin('Despliegue en servidor e inicio de sesión con Microsoft (fase de despliegue; CP-45 queda preparado).'),
    vin('Pruebas de carga con múltiples usuarios simultáneos (el uso es de un área pequeña). [POR CONFIRMAR]'),
    h1('3. Estrategia'),
    tabla(['Nivel', 'Qué se prueba', 'Cómo', 'Responsable'], [
      ['Unitaria', 'Reglas de negocio aisladas: nombres de archivo, evaluación de reglas, turnos, validaciones, cruces de planta', 'JUnit 5, sin red ni base de datos', 'Desarrollador'],
      ['Integración', 'API REST + base de datos + cliente Wolkvox y Teams', '@QuarkusTest con H2 y servidores HTTP simulados que responden como Wolkvox (según la documentación oficial) y Teams', 'Desarrollador'],
      ['Sistema', 'Flujos completos desde la página', 'Pruebas manuales guiadas por los casos; opcionalmente Playwright', 'Desarrollador'],
      ['No funcional', 'Concurrencia por token, memoria en exportes grandes, secretos fuera de logs, cabeceras de seguridad', 'Pruebas automáticas específicas y revisión de logs', 'Desarrollador'],
      ['Aceptación (UAT)', 'Uso real por el área', 'Piloto en operaciones reales desde el entorno de pruebas', 'Analistas y auxiliares de Workforce'],
    ], [1400, 3000, 3160, 1800]),
    h2('3.1 Datos de prueba'),
    vin('Respuestas simuladas de Wolkvox construidas con los ejemplos de la colección oficial de Postman (campaigns, campaign_15, agents, agents_in_skill).'),
    vin('Exporte sintético de 60.000 registros para la prueba de memoria.'),
    vin('En aceptación: una operación real con sus campañas, sin modificar datos en Wolkvox (solo consultas y exportes) ni en la base analítica (solo lectura).'),
    h2('3.2 Técnicas'),
    vin('Partición de equivalencias y valores límite (0 registros, 60.000 registros, 10.000 registros en el cargue futuro).'),
    vin('Pruebas basadas en casos de uso (flujo principal y alternos).'),
    vin('Pruebas de regresión automáticas en cada cambio (mvn test).'),
    h1('4. Entorno de pruebas'),
    tabla(['Entorno', 'Uso', 'Configuración'], [
      ['Local / integración continua', 'Unitarias e integración', 'Java 21, Maven, H2, servidores simulados'],
      ['Entorno de pruebas (equipo del responsable)', 'Sistema y aceptación', 'Java 21, H2 local, base analítica real con usuario de solo lectura, Wolkvox y Teams reales'],
    ], [2600, 2600, 4160]),
    h1('5. Casos de prueba'),
    h2('5.1 Pruebas unitarias'), tabla(encab, porNivel('Unitaria'), anchos), espacio(),
    h2('5.2 Pruebas de integración'), tabla(encab, porNivel('Integración'), anchos), espacio(),
    h2('5.3 Pruebas de sistema'), tabla(encab, porNivel('Sistema'), anchos), espacio(),
    h2('5.4 Pruebas no funcionales'), tabla(encab, porNivel('No funcional'), anchos), espacio(),
    h2('5.5 Pruebas de aceptación'), tabla(encab, porNivel('Aceptación'), anchos), espacio(),
    h1('6. Criterios de entrada y salida'),
    h2('6.1 Criterios de entrada'),
    vin('Requisitos de la fase aprobados por el responsable.'),
    vin('Código compilando y pruebas unitarias en verde para iniciar integración.'),
    vin('Entorno de pruebas con acceso a Wolkvox, Teams y la base analítica para iniciar aceptación.'),
    h2('6.2 Criterios de salida'),
    vin('100 % de los casos de prioridad Alta ejecutados y aprobados.'),
    vin('Ningún defecto crítico o alto abierto.'),
    vin('Todas las pruebas automáticas pasan (mvn test).'),
    vin('Aceptación firmada por la líder de Workforce tras el piloto.'),
    vin('Verificación al 100 % en el entorno de pruebas antes de planear el despliegue (CP-68).'),
    h2('6.3 Criterios de suspensión'),
    vin('El entorno de pruebas, Wolkvox o la base analítica no están disponibles para pruebas de sistema o aceptación.'),
    vin('Un defecto crítico impide continuar el flujo principal.'),
    h1('7. Gestión de defectos'),
    tabla(['Severidad', 'Definición', 'Ejemplo'], [
      ['Crítica', 'Impide usar una función principal o expone datos', 'El exporte no se genera; un token aparece en el log'],
      ['Alta', 'Resultado incorrecto sin alternativa', 'Nombre de archivo equivocado; alerta a un coordinador que no corresponde'],
      ['Media', 'Resultado incorrecto con alternativa', 'El estado "exportado hoy" no se actualiza'],
      ['Baja', 'Presentación o texto', 'Error ortográfico en un mensaje'],
    ], [1400, 4000, 3960]),
    p('Los defectos se registran como incidencias en el repositorio del proyecto, con pasos para reproducir, resultado esperado y obtenido, y severidad.'),
    h1('8. Entregables'),
    vin('Este plan de pruebas.'), vin('Libro de Excel con casos de prueba y matriz de trazabilidad.'),
    vin('Reporte de ejecución de pruebas automáticas (Maven Surefire).'), vin('Acta de aceptación del piloto.'),
    h1('9. Riesgos de las pruebas'),
    tabla(['Riesgo', 'Mitigación'], [
      ['Las respuestas simuladas no coinciden con Wolkvox real', 'Validar contra una operación real antes de la aceptación, solo con consultas.'],
      ['No hay campaña real con más de 60.000 registros para probar el aviso', 'Prueba automática con datos sintéticos (CP-28, CP-35).'],
      ['El piloto coincide con días de alta carga del área', 'Acordar la fecha del piloto con la líder del área.'],
      ['Por el límite de peticiones de Wolkvox, Exportar todas puede chocar con las alertas', 'Probar ambos botones con operaciones reales y ajustar con la retroalimentación (CP-40).'],
    ], [4680, 4680]),
  ];
}

(async () => {
  await documento('01-Vision-del-proyecto.docx', 'Documento de visión', 'Por qué existe el proyecto, problema, objetivos, alcance y criterios de éxito', 'Documento de visión (RUP)', vision());
  await documento('02-Especificacion-de-requisitos.docx', 'Especificación de requisitos (SRS)', 'Requisitos funcionales, no funcionales, de datos e interfaces', 'ISO/IEC/IEEE 29148:2018', srs());
  await documento('03-Casos-de-uso-e-historias.docx', 'Casos de uso e historias de usuario', 'Actores, diagrama de casos de uso, especificación de casos e historias con criterios de aceptación', 'UML 2.5 · Cockburn · Connextra / Gherkin', casosUso());
  await documento('04-Arquitectura.docx', 'Documento de arquitectura', 'Contexto, contenedores, componentes, modelo de datos, secuencias, despliegue y decisiones', 'Modelo C4 · arc42 · ADR', arquitectura());
  await documento('05-Plan-de-pruebas.docx', 'Plan de pruebas', 'Estrategia, niveles, casos de prueba y criterios de salida', 'ISO/IEC/IEEE 29119-3', planPruebas());
  console.log('listo');
})();
