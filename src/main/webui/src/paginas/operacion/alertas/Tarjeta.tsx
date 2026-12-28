import { useRef, useState, type FocusEvent } from 'react';
import { ActionIcon, Button, Card, Checkbox, Divider, Group, NumberInput, SegmentedControl, Select, Stack, Text, Textarea, TextInput, Title, Tooltip } from '@mantine/core';
import { useDebouncedValue } from '@mantine/hooks';
import { IconArrowDown, IconArrowUp } from '@tabler/icons-react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api, textoError } from '../../../api/cliente';
import type { AyudaTarjeta, ColorTexto, PlantillaTarjeta, VistaPreviaTarjeta } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { confirmar } from '../../../componentes/confirmar';
import { CajaError, Cargando, Mensaje } from '../../../componentes/Mensajes';
import { Seccion } from '../../../componentes/Pagina';
import { MensajeTeams } from '../../../componentes/VistaTeams';
import { useProteccionSalida } from '../../../hooks/useProteccionSalida';
import { useOperacion } from '../contexto';

const NOMBRES_COLOR: Record<ColorTexto, string> = { DEFAULT: 'Normal', ACCENT: 'Azul', GOOD: 'Verde', WARNING: 'Amarillo', ATTENTION: 'Rojo' };

type CampoTexto = 'titulo' | 'subtitulo' | 'mensaje' | 'encabezadoGrupo' | 'textoSinCoordinador' | 'piePagina' | 'jsonAvanzado'
  | 'tituloDesconexiones' | 'lineaDesconexion' | 'tituloSoloDesconexiones' | 'textoMasDesconexiones';

/**
 * Tarjeta de Teams: editor visual o avanzado (JSON) con vista previa en vivo. La vista previa la
 * arma el servidor con el mismo código que el envío real: lo que se ve es lo que llega a Teams.
 */
export function Tarjeta() {
  const op = useOperacion();
  const ayuda = useQuery({ queryKey: ['tarjeta-ayuda'], queryFn: () => api.get<AyudaTarjeta>('/tarjeta/ayuda'), staleTime: Infinity });
  const guardada = useQuery({
    queryKey: ['operacion', op.id, 'tarjeta'],
    queryFn: () => api.get<PlantillaTarjeta>(`/operaciones/${op.id}/tarjeta`),
    staleTime: Infinity,
  });
  if (ayuda.isPending || guardada.isPending) return <Cargando />;
  if (ayuda.isError) return <CajaError error={ayuda.error} />;
  if (guardada.isError) return <CajaError error={guardada.error} />;
  return <Editor ayuda={ayuda.data} inicial={guardada.data} />;
}

/** Las listas (grupos, alertas) no sirven en un texto simple del modo visual. */
const soloTexto = (variables: Record<string, string>) =>
  Object.fromEntries(Object.entries(variables).filter(([n]) => !['grupos', 'alertas', 'desconexiones'].includes(n)));

function Editor({ ayuda, inicial }: { ayuda: AyudaTarjeta; inicial: PlantillaTarjeta }) {
  const op = useOperacion();
  const [plantilla, setPlantilla] = useState<PlantillaTarjeta>(() => structuredClone(inicial));
  const [guardadaJson, setGuardadaJson] = useState(() => JSON.stringify(inicial));
  const [mensaje, setMensaje] = useState<{ ok: boolean; texto: string } | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [ocupado, setOcupado] = useState<string | null>(null);
  const campoActivo = useRef<{ clave: CampoTexto; el: HTMLInputElement | HTMLTextAreaElement } | null>(null);

  const sucio = JSON.stringify(plantilla) !== guardadaJson;
  useProteccionSalida(sucio, 'La tarjeta tiene cambios sin guardar. ¿Salir igual?');
  const avanzado = plantilla.modo === 'AVANZADO';

  // ---- Vista previa (se pide 350 ms después del último cambio) ----
  const [paraVista] = useDebouncedValue(JSON.stringify(plantilla), 350);
  const vista = useQuery({
    queryKey: ['operacion', op.id, 'tarjeta', 'vista', paraVista],
    queryFn: () => api.post<VistaPreviaTarjeta>(`/operaciones/${op.id}/tarjeta/vista-previa`, JSON.parse(paraVista)),
    placeholderData: keepPreviousData,
    retry: false,
  });

  const poner = <K extends keyof PlantillaTarjeta>(clave: K, valor: PlantillaTarjeta[K]) => setPlantilla((p) => ({ ...p, [clave]: valor }));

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
      ? <Textarea {...comunes} autosize minRows={3} onChange={(e) => poner(clave, e.currentTarget.value)} />
      : <TextInput {...comunes} onChange={(e) => poner(clave, e.currentTarget.value)} />;
  };

  const cambiarModo = async (modo: string) => {
    if (modo === plantilla.modo) return;
    if (modo === 'VISUAL') {
      if (!await confirmar('Volver al modo visual', 'La tarjeta usará el diseño del formulario visual. Tu JSON se conserva por si vuelves al modo avanzado.',
        { textoBoton: 'Usar modo visual' })) return;
      poner('modo', 'VISUAL');
      return;
    }
    let json = plantilla.jsonAvanzado;
    if (!json) {
      try {
        json = (await api.post<{ json: string }>('/tarjeta/json-avanzado', plantilla)).json;
      } catch (e) {
        aviso(textoError(e), 'error');
        return;
      }
    }
    setPlantilla((p) => ({ ...p, modo: 'AVANZADO', jsonAvanzado: json }));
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
    const r = await api.put<PlantillaTarjeta>(`/operaciones/${op.id}/tarjeta`, plantilla);
    setGuardadaJson(JSON.stringify(r));
    setPlantilla(structuredClone(r));
    aviso('Tarjeta guardada. Se usa desde el próximo reporte.', 'exito');
  });

  const probar = () => ejecutar('probar', async () => {
    const r = await api.post<{ ok: boolean; mensaje: string }>(`/operaciones/${op.id}/tarjeta/prueba`, plantilla);
    setMensaje({ ok: r.ok, texto: r.mensaje });
  });

  const desdeVisual = async () => {
    if ((plantilla.jsonAvanzado ?? '').trim() && !await confirmar('Reemplazar el JSON',
      'Se reemplazará el JSON actual por el diseño del modo visual.', { textoBoton: 'Reemplazar' })) return;
    try {
      const r = await api.post<{ json: string }>('/tarjeta/json-avanzado', { ...plantilla, modo: 'VISUAL' });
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

  const mover = (i: number, delta: number) => setPlantilla((p) => {
    const columnas = [...p.columnas];
    const [col] = columnas.splice(i, 1);
    columnas.splice(i + delta, 0, col);
    return { ...p, columnas };
  });
  const cambiarColumna = (i: number, cambio: Partial<PlantillaTarjeta['columnas'][number]>) =>
    setPlantilla((p) => ({ ...p, columnas: p.columnas.map((c, n) => (n === i ? { ...c, ...cambio } : c)) }));
  const nombreCampo = (clave: string) => ayuda.campos.find((c) => c.campo === clave)?.tituloPorDefecto || clave;

  const editorVisual = (
    <Stack>
      <Title order={4}>Encabezado</Title>
      <div className="grilla-campos">
        {campo('titulo', 'Título')}
        <Select label="Color del título" allowDeselect={false} value={plantilla.colorTitulo}
          data={ayuda.colores.map((c) => ({ value: c, label: NOMBRES_COLOR[c] ?? c }))}
          onChange={(v) => v && poner('colorTitulo', v as ColorTexto)} />
      </div>
      {campo('subtitulo', 'Subtítulo', 'Haz clic abajo en una variable para insertarla donde está el cursor.', { max: 500 })}
      {campo('mensaje', 'Mensaje (opcional)', 'Un texto antes de la lista. **negrita** y _cursiva_ funcionan como en Teams.', { area: true, max: 2000 })}
      {chips(soloTexto(ayuda.variables), 'Variables disponibles')}
      <Divider />
      <Title order={4}>Agrupación</Title>
      <Checkbox label="Agrupar las alertas por coordinador" description="Cada coordinador queda etiquetado (@) en su grupo."
        checked={plantilla.agruparPorCoordinador} onChange={(e) => poner('agruparPorCoordinador', e.currentTarget.checked)} />
      {plantilla.agruparPorCoordinador && (
        <>
          {campo('encabezadoGrupo', 'Encabezado de cada grupo', 'Puedes usar {coordinador} (se etiqueta) y {cantidad}.')}
          {campo('textoSinCoordinador', 'Texto para agentes sin coordinador', 'Se muestra en lugar del coordinador cuando el agente no está en la planta activa.')}
        </>
      )}
      <Divider />
      <Title order={4}>Columnas de cada alerta</Title>
      <Text size="sm" c="dimmed">Marca las que quieres ver, cámbiales el título y ordénalas con las flechas.</Text>
      <Stack gap={6}>
        {plantilla.columnas.map((col, i) => (
          <Group key={col.campo} gap="xs" wrap="nowrap" className={col.visible ? undefined : 'columna-oculta'}>
            <Checkbox aria-label="Mostrar columna" checked={col.visible} onChange={(e) => cambiarColumna(i, { visible: e.currentTarget.checked })} />
            <TextInput aria-label="Título de la columna" maxLength={40} value={col.titulo} flex={1}
              description={nombreCampo(col.campo)} onChange={(e) => cambiarColumna(i, { titulo: e.currentTarget.value })} />
            <ActionIcon variant="default" aria-label="Subir" title="Subir" disabled={i === 0} onClick={() => mover(i, -1)}><IconArrowUp size={16} /></ActionIcon>
            <ActionIcon variant="default" aria-label="Bajar" title="Bajar" disabled={i === plantilla.columnas.length - 1} onClick={() => mover(i, 1)}><IconArrowDown size={16} /></ActionIcon>
          </Group>
        ))}
      </Stack>
      <Checkbox label="Resaltar en rojo cuánto se pasó (Exceso)" checked={plantilla.resaltarExceso}
        onChange={(e) => poner('resaltarExceso', e.currentTarget.checked)} />
      <NumberInput label="Máximo de alertas en la tarjeta" description="Si hay más, la tarjeta dice cuántas faltan. El Excel del reporte siempre trae todas."
        min={1} max={100} value={plantilla.maxFilas} onChange={(v) => poner('maxFilas', Math.max(1, Math.min(100, Number(v) || 1)))} w={260} />
      <Card withBorder radius="md" padding="md" className="cajon-desconexiones">
        <Stack gap="sm">
          <div>
            <Title order={4}>Desconexiones</Title>
            <Text size="sm" c="dimmed">
              Bloque aparte que sale debajo de las alertas de tiempo de cada coordinador, con los agentes desconectados
              que se notifican en el reporte. No muestra límite: solo desde qué hora está desconectado y cuánto tiempo lleva.
            </Text>
          </div>
          {campo('tituloDesconexiones', 'Título del bloque')}
          {campo('lineaDesconexion', 'Texto de cada desconexión', 'Una línea por agente.', { max: 500 })}
          {chips(ayuda.variablesDesconexion, 'Variables de cada desconexión')}
          <Group align="flex-end" wrap="nowrap" gap="sm">
            <NumberInput label="Máximo por coordinador" min={1} max={50} allowDecimal={false} w={170}
              value={plantilla.maxDesconexiones} onChange={(v) => poner('maxDesconexiones', Math.max(1, Math.min(50, Number(v) || 1)))} />
            <Stack gap={0} flex={1}>
              {campo('textoMasDesconexiones', 'Texto cuando hay más', 'Sale debajo de la lista si el coordinador tiene más desconectados. Usa {mas_desconexiones}.')}
            </Stack>
          </Group>
          {campo('tituloSoloDesconexiones', 'Título cuando el reporte solo trae desconexiones',
            'Si en un reporte no hay alertas de tiempo pero sí desconexiones, la tarjeta sale con este título, la operación, la fecha y la hora, sin conteo de alertas ni pie del Excel.')}
        </Stack>
      </Card>
      <Divider />
      {campo('piePagina', 'Pie de la tarjeta (opcional)', 'Ej. Reporte: {archivo}', { max: 500 })}
    </Stack>
  );

  const editorAvanzado = (
    <Stack>
      <Mensaje tipo="info" titulo="Modo avanzado: editas el JSON de la Adaptive Card." lista={[
        'Variables con ${nombre}. Para repetir un elemento por cada grupo o alerta: "$data": "${grupos}" o "$data": "${alertas}".',
        'Para mostrar algo solo a veces: "$when": "${hay_mas}". Es la misma sintaxis del Adaptive Cards Designer de Microsoft (adaptivecards.io/designer).',
        'Los coordinadores se etiquetan solos cuando usas ${coordinador}.',
      ]} />
      <Group gap="xs">
        <Button size="xs" variant="default" onClick={desdeVisual}>Generar desde el modo visual</Button>
        <Button size="xs" variant="default" onClick={ordenarJson}>Ordenar el JSON</Button>
      </Group>
      <Textarea className="editor-json" aria-label="JSON de la tarjeta" spellCheck={false} autosize minRows={18}
        value={plantilla.jsonAvanzado ?? ''} onFocus={alEnfocar('jsonAvanzado')}
        onChange={(e) => poner('jsonAvanzado', e.currentTarget.value)}
        onKeyDown={(e) => {
          if (e.key !== 'Tab') return;
          e.preventDefault();
          const el = e.currentTarget;
          const ini = el.selectionStart;
          const valor = el.value.slice(0, ini) + '  ' + el.value.slice(el.selectionEnd);
          poner('jsonAvanzado', valor);
          requestAnimationFrame(() => { el.selectionStart = el.selectionEnd = ini + 2; });
        }} />
      {chips(soloTexto(ayuda.variables), 'Variables generales')}
      {chips(ayuda.variablesGrupo, 'Dentro de "$data": "${grupos}"')}
      {chips(ayuda.variablesAlerta, 'Dentro de "$data": "${alertas}"')}
      {chips(ayuda.variablesDesconexion, 'Dentro de "$data": "${desconexiones}"')}
    </Stack>
  );

  const v = vista.data;
  return (
    <div className="grilla-editor">
      <Seccion>
        <SegmentedControl value={plantilla.modo} onChange={cambiarModo} aria-label="Modo del editor"
          data={[{ value: 'VISUAL', label: 'Visual' }, { value: 'AVANZADO', label: 'Avanzado (JSON)' }]} />
        {avanzado ? editorAvanzado : editorVisual}
      </Seccion>
      <div className="pegajoso">
        <Seccion titulo="Vista previa en Teams" descripcion="Con datos de ejemplo. Así se verá el mensaje en el canal.">
          {v ? <MensajeTeams tarjeta={v.tarjeta} desactualizada={vista.isError} /> : vista.isError ? null : <Cargando texto="Cargando vista previa…" />}
          {v && <Text size="xs" c="dimmed">Tamaño: {(v.bytes / 1024).toFixed(1)} KB de 28 KB · {v.filasMostradas} fila(s) máx.</Text>}
          {vista.isError && <CajaError error={vista.error} />}
          {!vista.isError && v && v.advertencias.length > 0 && <Mensaje tipo="aviso" titulo="Revisa:" lista={v.advertencias} />}
          {mensaje && <Mensaje tipo={mensaje.ok ? 'exito' : 'error'} titulo={mensaje.texto} />}
          {error !== null && <CajaError error={error} />}
          <Group>
            <Button loading={ocupado === 'guardar'} onClick={guardar}>Guardar tarjeta</Button>
            <Text size="sm" c={sucio ? 'orange' : 'dimmed'} fw={sucio ? 600 : undefined}>{sucio ? '● Cambios sin guardar' : 'Todo guardado'}</Text>
          </Group>
          <Group gap="xs">
            <Button variant="default" size="xs" loading={ocupado === 'probar'} onClick={probar}>Enviar prueba a Teams</Button>
            <Button variant="default" size="xs" disabled={!sucio} onClick={() => setPlantilla(JSON.parse(guardadaJson))}>Descartar cambios</Button>
            <Button variant="default" size="xs" onClick={async () => {
              if (!await confirmar('Restaurar diseño original', 'La tarjeta vuelve al diseño de fábrica (todavía no se guarda).', { textoBoton: 'Restaurar' })) return;
              setPlantilla(structuredClone(ayuda.porDefecto));
            }}>Restaurar diseño original</Button>
          </Group>
        </Seccion>
      </div>
    </div>
  );
}
