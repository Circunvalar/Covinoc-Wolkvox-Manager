import { useRef, useState, type FocusEvent } from 'react';
import {
  ActionIcon, Button, Card, Checkbox, Divider, Group, MultiSelect, NumberInput, SegmentedControl, Select, Stack, Text,
  Textarea, TextInput, Title, Tooltip,
} from '@mantine/core';
import { useDebouncedValue } from '@mantine/hooks';
import { IconArrowDown, IconArrowUp } from '@tabler/icons-react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api, textoError } from '../../api/cliente';
import type {
  AyudaAvance, BloqueAvance, ColorTexto, ColumnaAvance, PlantillaAvance, TipoBloqueAvance, VistaPreviaAvance,
} from '../../api/tipos';
import { aviso } from '../../componentes/avisos';
import { confirmar } from '../../componentes/confirmar';
import { CajaError, Cargando, Mensaje } from '../../componentes/Mensajes';
import { Seccion } from '../../componentes/Pagina';
import { MensajeTeams } from '../../componentes/VistaTeams';
import { useProteccionSalida } from '../../hooks/useProteccionSalida';
import { useOperacion } from './contexto';

const NOMBRES_COLOR: Record<ColorTexto, string> = { DEFAULT: 'Normal', ACCENT: 'Azul', GOOD: 'Verde', WARNING: 'Amarillo', ATTENTION: 'Rojo' };
const COLORES: ColorTexto[] = ['DEFAULT', 'ACCENT', 'GOOD', 'WARNING', 'ATTENTION'];

const NOMBRES_BLOQUE: Record<TipoBloqueAvance, string> = {
  CAMPANAS: 'Campañas (totales de cada campaña)',
  ASESORES: 'Por asesor · bases asignadas',
  FREE: 'Por asesor · bases free',
  COORDINADORES: 'Por coordinador',
};

const ORDENES = [
  { value: 'COORDINADOR', label: 'Por coordinador y luego el % más bajo' },
  { value: 'MENOR_PORCENTAJE', label: 'El % más bajo primero' },
  { value: 'MAYOR_PORCENTAJE', label: 'El % más alto primero' },
  { value: 'MAS_GESTIONADOS', label: 'Más gestionados primero' },
  { value: 'NOMBRE', label: 'Por nombre' },
];

type CampoTexto = 'titulo' | 'subtitulo' | 'mensaje' | 'lineaCoordinadores' | 'encabezadoCoordinador' | 'piePagina' | 'jsonAvanzado';

/**
 * Editor del mensaje del avance preview en Teams: qué tablas y columnas salen, a qué coordinadores,
 * un mensaje o uno por coordinador, colores y textos. La vista previa la arma el servidor con el
 * mismo código del envío real (con datos de ejemplo).
 */
export function AvanceMensaje() {
  const op = useOperacion();
  const ayuda = useQuery({ queryKey: ['avance-ayuda'], queryFn: () => api.get<AyudaAvance>(`/operaciones/${op.id}/avance/plantilla/ayuda`), staleTime: Infinity });
  const guardada = useQuery({
    queryKey: ['operacion', op.id, 'avance', 'plantilla'],
    queryFn: () => api.get<PlantillaAvance>(`/operaciones/${op.id}/avance/plantilla`),
    staleTime: Infinity,
  });
  const coordinadores = useQuery({
    queryKey: ['operacion', op.id, 'avance', 'coordinadores'],
    queryFn: () => api.get<string[]>(`/operaciones/${op.id}/avance/coordinadores`),
  });
  if (ayuda.isPending || guardada.isPending) return <Cargando />;
  if (ayuda.isError) return <CajaError error={ayuda.error} />;
  if (guardada.isError) return <CajaError error={guardada.error} />;
  return <Editor ayuda={ayuda.data} inicial={guardada.data} coordinadores={coordinadores.data ?? []}
    errorCoordinadores={coordinadores.isError ? coordinadores.error : null} />;
}

function Editor({ ayuda, inicial, coordinadores, errorCoordinadores }: {
  ayuda: AyudaAvance; inicial: PlantillaAvance; coordinadores: string[]; errorCoordinadores: unknown;
}) {
  const op = useOperacion();
  const [plantilla, setPlantilla] = useState<PlantillaAvance>(() => structuredClone(inicial));
  const [guardadaJson, setGuardadaJson] = useState(() => JSON.stringify(inicial));
  const [mensaje, setMensaje] = useState<{ ok: boolean; texto: string } | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [ocupado, setOcupado] = useState<string | null>(null);
  const campoActivo = useRef<{ clave: CampoTexto; el: HTMLInputElement | HTMLTextAreaElement } | null>(null);

  const sucio = JSON.stringify(plantilla) !== guardadaJson;
  useProteccionSalida(sucio, 'El mensaje tiene cambios sin guardar. ¿Salir igual?');
  const avanzado = plantilla.modo === 'AVANZADO';
  const porCoordinador = plantilla.envio === 'POR_COORDINADOR';

  // ---- Vista previa (350 ms después del último cambio) ----
  const [paraVista] = useDebouncedValue(JSON.stringify(plantilla), 350);
  const vista = useQuery({
    queryKey: ['operacion', op.id, 'avance', 'vista', paraVista],
    queryFn: () => api.post<VistaPreviaAvance>(`/operaciones/${op.id}/avance/plantilla/vista-previa`, JSON.parse(paraVista)),
    placeholderData: keepPreviousData,
    retry: false,
  });

  const poner = <K extends keyof PlantillaAvance>(clave: K, valor: PlantillaAvance[K]) => setPlantilla((p) => ({ ...p, [clave]: valor }));

  const alEnfocar = (clave: CampoTexto) => (e: FocusEvent<HTMLInputElement | HTMLTextAreaElement>) => {
    campoActivo.current = { clave, el: e.currentTarget };
  };

  const insertarVariable = (nombre: string) => {
    const activo = campoActivo.current;
    if (!activo || !document.body.contains(activo.el)) {
      aviso('Primero haz clic en el texto donde quieres poner la variable.');
      return;
    }
    const texto = avanzado ? '${' + nombre + '}' : '{' + nombre + '}';
    const valor = String(plantilla[activo.clave] ?? '');
    const ini = activo.el.selectionStart ?? valor.length;
    const fin = activo.el.selectionEnd ?? valor.length;
    poner(activo.clave, valor.slice(0, ini) + texto + valor.slice(fin));
    requestAnimationFrame(() => {
      activo.el.focus();
      activo.el.selectionStart = activo.el.selectionEnd = ini + texto.length;
    });
  };

  const chips = (variables: Record<string, string>, titulo: string) => (
    <Stack gap={4}>
      <Text size="sm" fw={600}>{titulo}</Text>
      <Group gap={6}>
        {Object.entries(variables).map(([nombre, descripcion]) => (
          <Tooltip key={nombre} label={descripcion} multiline w={260}>
            <Button size="compact-xs" variant="light" radius="xl" className="mono"
              onMouseDown={(e) => e.preventDefault()} onClick={() => insertarVariable(nombre)}>
              {avanzado ? '${' + nombre + '}' : '{' + nombre + '}'}
            </Button>
          </Tooltip>
        ))}
      </Group>
    </Stack>
  );

  const campo = (clave: CampoTexto, etiqueta: string, descripcion?: string, opciones: { area?: boolean; max?: number } = {}) => {
    const comunes = {
      label: etiqueta, description: descripcion, maxLength: opciones.max ?? 300,
      value: String(plantilla[clave] ?? ''), onFocus: alEnfocar(clave),
    };
    return opciones.area
      ? <Textarea {...comunes} autosize minRows={2} onChange={(e) => poner(clave, e.currentTarget.value)} />
      : <TextInput {...comunes} onChange={(e) => poner(clave, e.currentTarget.value)} />;
  };

  // ---- Tablas y columnas ----
  const cambiarBloque = (i: number, cambio: Partial<BloqueAvance>) =>
    setPlantilla((p) => ({ ...p, bloques: p.bloques.map((b, n) => (n === i ? { ...b, ...cambio } : b)) }));
  const moverBloque = (i: number, delta: number) => setPlantilla((p) => {
    const bloques = [...p.bloques];
    const [b] = bloques.splice(i, 1);
    bloques.splice(i + delta, 0, b);
    return { ...p, bloques };
  });
  const cambiarColumna = (i: number, c: number, cambio: Partial<ColumnaAvance>) =>
    cambiarBloque(i, { columnas: plantilla.bloques[i].columnas.map((col, n) => (n === c ? { ...col, ...cambio } : col)) });
  const moverColumna = (i: number, c: number, delta: number) => {
    const columnas = [...plantilla.bloques[i].columnas];
    const [col] = columnas.splice(c, 1);
    columnas.splice(c + delta, 0, col);
    cambiarBloque(i, { columnas });
  };
  const nombreColumna = (tipo: TipoBloqueAvance, variable: string) =>
    ayuda.campos[tipo]?.find((c) => c.variable === variable)?.tituloPorDefecto ?? variable;

  const cambiarModo = async (modo: string) => {
    if (modo === plantilla.modo) return;
    if (modo === 'VISUAL') {
      if (!await confirmar('Volver al modo visual', 'El mensaje usará el diseño del formulario visual. Tu JSON se conserva por si vuelves al modo avanzado.',
        { textoBoton: 'Usar modo visual' })) return;
      poner('modo', 'VISUAL');
      return;
    }
    let json = plantilla.jsonAvanzado;
    if (!json) {
      try {
        json = (await api.post<{ json: string }>(`/operaciones/${op.id}/avance/plantilla/json-avanzado`, plantilla)).json;
      } catch (e) {
        aviso(textoError(e), 'error');
        return;
      }
    }
    setPlantilla((p) => ({ ...p, modo: 'AVANZADO', jsonAvanzado: json }));
  };

  const desdeVisual = async () => {
    if ((plantilla.jsonAvanzado ?? '').trim() && !await confirmar('Reemplazar el JSON',
      'Se reemplazará el JSON actual por el diseño del modo visual.', { textoBoton: 'Reemplazar' })) return;
    try {
      const r = await api.post<{ json: string }>(`/operaciones/${op.id}/avance/plantilla/json-avanzado`, { ...plantilla, modo: 'VISUAL' });
      poner('jsonAvanzado', r.json);
    } catch (e) {
      aviso(textoError(e), 'error');
    }
  };

  const ordenarJson = () => {
    try {
      poner('jsonAvanzado', JSON.stringify(JSON.parse(plantilla.jsonAvanzado ?? ''), null, 2));
    } catch (e) {
      aviso('El JSON tiene un error: ' + textoError(e), 'error');
    }
  };

  const ejecutar = async (clave: string, fn: () => Promise<void>) => {
    setOcupado(clave);
    setError(null);
    setMensaje(null);
    try {
      await fn();
    } catch (e) {
      setError(e);
    } finally {
      setOcupado(null);
    }
  };

  const guardar = () => ejecutar('guardar', async () => {
    const r = await api.put<PlantillaAvance>(`/operaciones/${op.id}/avance/plantilla`, plantilla);
    setGuardadaJson(JSON.stringify(r));
    setPlantilla(structuredClone(r));
    aviso('Mensaje guardado. Se usa desde el próximo envío del avance.', 'exito');
  });

  const probar = () => ejecutar('probar', async () => {
    const r = await api.post<{ ok: boolean; mensaje: string }>(`/operaciones/${op.id}/avance/plantilla/prueba`, plantilla);
    setMensaje({ ok: r.ok, texto: r.mensaje });
  });

  // Los coordinadores elegidos que ya no están en la planta se siguen mostrando para poder quitarlos
  const opcionesCoordinador = [...new Set([...coordinadores, ...plantilla.coordinadores])];

  const editorVisual = (
    <Stack>
      <Title order={4}>Encabezado</Title>
      <div className="grilla-campos">
        {campo('titulo', 'Título')}
        <Select label="Color del título" allowDeselect={false} value={plantilla.colorTitulo}
          data={COLORES.map((c) => ({ value: c, label: NOMBRES_COLOR[c] }))}
          onChange={(v) => v && poner('colorTitulo', v as ColorTexto)} />
      </div>
      {campo('subtitulo', 'Subtítulo', 'Haz clic abajo en una variable para insertarla donde está el cursor.', { max: 500 })}
      {campo('mensaje', 'Mensaje (opcional)', 'Un texto antes de las tablas. **negrita** y _cursiva_ funcionan como en Teams.', { area: true, max: 2000 })}
      {chips(ayuda.variables, 'Variables disponibles')}
      <Divider />

      <Title order={4}>Envío y coordinadores</Title>
      <SegmentedControl value={plantilla.envio} aria-label="Cómo se envía"
        onChange={(v) => poner('envio', v as PlantillaAvance['envio'])}
        data={[{ value: 'UNO', label: 'Un solo mensaje' }, { value: 'POR_COORDINADOR', label: 'Un mensaje por coordinador' }]} />
      <Text size="sm" c="dimmed">
        {porCoordinador
          ? 'Cada coordinador recibe su propio mensaje con solo sus asesores, y queda etiquetado (@). Las campañas salen completas en cada mensaje.'
          : 'Un mensaje con todos los coordinadores elegidos. Todos quedan etiquetados (@).'}
      </Text>
      <MultiSelect label="Coordinadores" placeholder={plantilla.coordinadores.length ? undefined : 'Todos'}
        description="Déjalo vacío para incluir a todos. Solo salen los asesores de los coordinadores elegidos."
        data={opcionesCoordinador} value={plantilla.coordinadores} searchable clearable
        nothingFoundMessage="No está en la planta activa" onChange={(v) => poner('coordinadores', v)} />
      {errorCoordinadores !== null && <Text size="xs" c="red">No se pudo leer la planta activa: {textoError(errorCoordinadores)}</Text>}
      {porCoordinador
        ? campo('encabezadoCoordinador', 'Encabezado de cada mensaje', 'Usa {coordinador} para etiquetarlo (@).')
        : campo('lineaCoordinadores', 'Línea de coordinadores', 'Usa {coordinadores} para etiquetarlos (@). Vacío para no mostrarla.')}
      <Divider />

      <Title order={4}>Tablas</Title>
      <Text size="sm" c="dimmed">Marca las tablas y columnas que quieres ver, cámbiales el título y ordénalas con las flechas.</Text>
      {plantilla.bloques.map((b, i) => (
        <Card key={b.tipo} withBorder radius="md" padding="sm" className={b.visible ? undefined : 'columna-oculta'}>
          <Stack gap="xs">
            <Group gap="xs" wrap="nowrap">
              <Checkbox aria-label={`Mostrar ${NOMBRES_BLOQUE[b.tipo]}`} checked={b.visible}
                onChange={(e) => cambiarBloque(i, { visible: e.currentTarget.checked })} />
              <TextInput aria-label={`Título de ${NOMBRES_BLOQUE[b.tipo]}`} maxLength={200} value={b.titulo} flex={1}
                description={NOMBRES_BLOQUE[b.tipo]} onChange={(e) => cambiarBloque(i, { titulo: e.currentTarget.value })} />
              <ActionIcon variant="default" aria-label="Subir tabla" title="Subir tabla" disabled={i === 0} onClick={() => moverBloque(i, -1)}><IconArrowUp size={16} /></ActionIcon>
              <ActionIcon variant="default" aria-label="Bajar tabla" title="Bajar tabla" disabled={i === plantilla.bloques.length - 1} onClick={() => moverBloque(i, 1)}><IconArrowDown size={16} /></ActionIcon>
            </Group>
            {b.visible && (
              <Stack gap={4} pl={34}>
                {b.columnas.map((c, n) => (
                  <Group key={c.campo} gap="xs" wrap="nowrap" className={c.visible ? undefined : 'columna-oculta'}>
                    <Checkbox size="xs" aria-label={`Mostrar columna ${nombreColumna(b.tipo, c.campo)}`} checked={c.visible}
                      onChange={(e) => cambiarColumna(i, n, { visible: e.currentTarget.checked })} />
                    <TextInput size="xs" aria-label={`Título de la columna ${nombreColumna(b.tipo, c.campo)}`} maxLength={40} value={c.titulo} flex={1}
                      onChange={(e) => cambiarColumna(i, n, { titulo: e.currentTarget.value })} />
                    <Text size="xs" c="dimmed" w={110} truncate>{nombreColumna(b.tipo, c.campo)}</Text>
                    <ActionIcon size="sm" variant="default" aria-label="Subir columna" disabled={n === 0} onClick={() => moverColumna(i, n, -1)}><IconArrowUp size={14} /></ActionIcon>
                    <ActionIcon size="sm" variant="default" aria-label="Bajar columna" disabled={n === b.columnas.length - 1} onClick={() => moverColumna(i, n, 1)}><IconArrowDown size={14} /></ActionIcon>
                  </Group>
                ))}
              </Stack>
            )}
          </Stack>
        </Card>
      ))}
      <div className="grilla-campos">
        <Select label="Orden de los asesores" allowDeselect={false} value={plantilla.orden} data={ORDENES}
          onChange={(v) => v && poner('orden', v as PlantillaAvance['orden'])} />
        <NumberInput label="Solo asesores por debajo de (%)" description="Bases asignadas. Vacío = todos."
          min={1} max={100} suffix="%" value={plantilla.soloPorDebajoDe ?? ''} allowDecimal={false}
          onChange={(v) => poner('soloPorDebajoDe', v === '' || v === null ? null : Math.max(1, Math.min(100, Number(v))))} />
      </div>
      <Divider />

      <Title order={4}>Colores del %</Title>
      <SegmentedControl value={plantilla.colores} aria-label="Colores del porcentaje"
        onChange={(v) => poner('colores', v as PlantillaAvance['colores'])}
        data={[{ value: 'RELATIVO', label: 'Del más bajo al más alto' }, { value: 'FIJO', label: 'Rangos fijos' }, { value: 'NINGUNO', label: 'Sin color' }]} />
      {plantilla.colores === 'RELATIVO' && (
        <Text size="sm" c="dimmed">Como la escala de color del Excel: el tercio más bajo de cada tabla en rojo, el del medio en amarillo y el más alto en verde.</Text>
      )}
      {plantilla.colores === 'FIJO' && (
        <Group align="flex-end">
          <NumberInput label="Rojo por debajo de" min={0} max={100} suffix="%" w={170} allowDecimal={false}
            value={plantilla.rojoHasta} onChange={(v) => poner('rojoHasta', Number(v) || 0)} />
          <NumberInput label="Amarillo por debajo de" min={0} max={100} suffix="%" w={170} allowDecimal={false}
            value={plantilla.amarilloHasta} onChange={(v) => poner('amarilloHasta', Number(v) || 0)} />
          <Text size="sm" c="dimmed" pb={8}>Desde {plantilla.amarilloHasta}% en verde.</Text>
        </Group>
      )}
      <Divider />
      {campo('piePagina', 'Pie del mensaje (opcional)', 'Ej. Total gestionado: {total_porcentaje}', { max: 500 })}
    </Stack>
  );

  const editorAvanzado = (
    <Stack>
      <Mensaje tipo="info" titulo="Modo avanzado: editas el JSON de la Adaptive Card." lista={[
        'Variables con ${nombre}. Para repetir una fila por cada asesor: "$data": "${lista_asesores}" (igual con lista_campanas, lista_free y lista_coordinadores).',
        'Para mostrar algo solo a veces: "$when": "${hay_asesores}". Es la misma sintaxis del Adaptive Cards Designer de Microsoft.',
        'Los coordinadores se etiquetan solos con ${coordinadores}, ${coordinador} y la columna coordinador de lista_coordinadores. Si el mensaje no cabe, las filas se reparten en varios: usa ${parte}.',
        'Los coordinadores elegidos, el filtro, el orden, los colores y "un mensaje por coordinador" del modo visual también aplican aquí.',
      ]} />
      <Group gap="xs">
        <Button size="xs" variant="default" onClick={desdeVisual}>Generar desde el modo visual</Button>
        <Button size="xs" variant="default" onClick={ordenarJson}>Ordenar el JSON</Button>
      </Group>
      <Textarea className="editor-json" aria-label="JSON del mensaje" spellCheck={false} autosize minRows={18}
        value={plantilla.jsonAvanzado ?? ''} onFocus={alEnfocar('jsonAvanzado')}
        onChange={(e) => poner('jsonAvanzado', e.currentTarget.value)}
        onKeyDown={(e) => {
          if (e.key !== 'Tab') return;
          e.preventDefault();
          const el = e.currentTarget;
          const ini = el.selectionStart;
          poner('jsonAvanzado', el.value.slice(0, ini) + '  ' + el.value.slice(el.selectionEnd));
          requestAnimationFrame(() => { el.selectionStart = el.selectionEnd = ini + 2; });
        }} />
      {chips(ayuda.variables, 'Variables generales')}
      <Stack gap={4}>
        <Text size="sm" fw={600}>Listas y campos de cada fila</Text>
        {Object.entries(ayuda.variablesFila).map(([nombre, descripcion]) => (
          <Text key={nombre} size="xs"><span className="mono">{nombre}</span> · <Text span c="dimmed" size="xs">{descripcion}</Text></Text>
        ))}
      </Stack>
    </Stack>
  );

  const v = vista.data;
  return (
    <div className="grilla-editor">
      <Seccion titulo="Mensaje del avance en Teams"
        descripcion="Personaliza la tabla que se envía al grupo, a mano o automáticamente. Se usa en todos los envíos del avance de esta operación.">
        <SegmentedControl value={plantilla.modo} onChange={cambiarModo} aria-label="Modo del editor"
          data={[{ value: 'VISUAL', label: 'Visual' }, { value: 'AVANZADO', label: 'Avanzado (JSON)' }]} />
        {avanzado ? editorAvanzado : editorVisual}
      </Seccion>
      <div className="pegajoso">
        <Seccion titulo="Vista previa en Teams" descripcion="Con datos de ejemplo (inventados). Así se verá en el canal.">
          {v ? (
            <Stack gap="xs" className="vista-mensajes">
              {v.tarjetas.map((t, i) => <MensajeTeams key={i} tarjeta={t} desactualizada={vista.isError} />)}
            </Stack>
          ) : vista.isError ? null : <Cargando texto="Cargando vista previa…" />}
          {v && v.tarjetas.length > 0 && (
            <Text size="xs" c="dimmed">
              {v.tarjetas.length} mensaje(s) · {v.bytes.map((b) => (b / 1024).toFixed(1) + ' KB').join(', ')} de 28 KB cada uno
            </Text>
          )}
          {vista.isError && <CajaError error={vista.error} />}
          {!vista.isError && v && v.advertencias.length > 0 && <Mensaje tipo="aviso" titulo="Revisa:" lista={v.advertencias} />}
          {mensaje && <Mensaje tipo={mensaje.ok ? 'exito' : 'error'} titulo={mensaje.texto} />}
          {error !== null && <CajaError error={error} />}
          <Group>
            <Button loading={ocupado === 'guardar'} onClick={guardar}>Guardar mensaje</Button>
            <Text size="sm" c={sucio ? 'orange' : 'dimmed'} fw={sucio ? 600 : undefined}>{sucio ? '● Cambios sin guardar' : 'Todo guardado'}</Text>
          </Group>
          <Group gap="xs">
            <Tooltip label="Con datos de ejemplo y sin etiquetar a nadie" withArrow>
              <Button variant="default" size="xs" loading={ocupado === 'probar'} onClick={probar}>Enviar prueba a Teams</Button>
            </Tooltip>
            <Button variant="default" size="xs" disabled={!sucio} onClick={() => setPlantilla(JSON.parse(guardadaJson))}>Descartar cambios</Button>
            <Button variant="default" size="xs" onClick={async () => {
              if (!await confirmar('Restaurar diseño original', 'El mensaje vuelve al diseño de fábrica (todavía no se guarda).', { textoBoton: 'Restaurar' })) return;
              setPlantilla(structuredClone(ayuda.porDefecto));
            }}>Restaurar diseño original</Button>
          </Group>
        </Seccion>
      </div>
    </div>
  );
}
