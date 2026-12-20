import { useMemo, useRef, useState } from 'react';
import { ActionIcon, Autocomplete, Button, Checkbox, Group, NumberInput, Stack, Table, Text, TextInput } from '@mantine/core';
import { IconDownload, IconPlus, IconUpload, IconX } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import { api, urlDescarga } from '../../../api/cliente';
import type { Regla, ReglasOperacion } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { CajaError, Cargando, Mensaje, type TipoMensaje } from '../../../componentes/Mensajes';
import { Seccion } from '../../../componentes/Pagina';
import { Tabla } from '../../../componentes/Tabla';
import { useProteccionSalida } from '../../../hooks/useProteccionSalida';
import { minutosAHora } from '../../../lib/formato';
import { useOperacion, useRecargarOperacion } from '../contexto';

const METRICAS_WOLKVOX = ['acw_time', 'aht_time', 'ring_time', 'ready_time', 'inbound_time'];

type Lista = 'estados' | 'metricas';
interface Editable { estados: Regla[]; metricas: Regla[] }

/** Reglas de tiempo: estados y métricas con su límite (las "alertas" de la operación). */
export function Reglas() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'reglas'],
    queryFn: () => api.get<ReglasOperacion>(`/operaciones/${op.id}/reglas`),
  });
  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) return <CajaError error={consulta.error} />;
  return <Editor datos={consulta.data} />;
}

const copia = (r: { estados: Regla[]; metricas: Regla[] }): Editable =>
  ({ estados: r.estados.map((x) => ({ ...x })), metricas: r.metricas.map((x) => ({ ...x })) });

function Editor({ datos }: { datos: ReglasOperacion }) {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const [reglas, setReglas] = useState<Editable>(() => copia(datos));
  const [original, setOriginal] = useState(() => JSON.stringify(copia(datos)));
  const [mensaje, setMensaje] = useState<{ tipo: TipoMensaje; titulo: string; lista: string[] } | null>(null);
  const [error, setError] = useState<unknown>(null);
  const [guardando, setGuardando] = useState(false);
  const archivo = useRef<HTMLInputElement>(null);
  const sucio = JSON.stringify(reglas) !== original;
  useProteccionSalida(sucio, 'Hay cambios sin guardar en las reglas. ¿Salir igual?');

  const cambiar = (lista: Lista, i: number, cambio: Partial<Regla>) =>
    setReglas((r) => ({ ...r, [lista]: r[lista].map((x, n) => (n === i ? { ...x, ...cambio } : x)) }));
  const agregar = (lista: Lista, nombre = '', minutos = 15) =>
    setReglas((r) => ({ ...r, [lista]: [...r[lista], { nombre, minutos, activa: true, notas: '' }] }));
  const quitar = (lista: Lista, i: number) =>
    setReglas((r) => ({ ...r, [lista]: r[lista].filter((_, n) => n !== i) }));

  const aplicar = (r: { estados: Regla[]; metricas: Regla[] }) => {
    const nuevo = copia(r);
    setReglas(nuevo);
    setOriginal(JSON.stringify(nuevo));
  };

  const guardar = async () => {
    setGuardando(true);
    setError(null);
    setMensaje(null);
    try {
      aplicar(await api.put<ReglasOperacion>(`/operaciones/${op.id}/reglas`, { ...reglas, estadosVistos: [], advertencias: [] }));
      aviso('Reglas guardadas. Se usan desde el próximo reporte.', 'exito');
      await recargar(op.id);
    } catch (e) {
      setError(e);
    } finally {
      setGuardando(false);
    }
  };

  const importar = async (f: File | undefined) => {
    if (!f) return;
    if (sucio && !window.confirm('Importar reemplaza las reglas actuales y se perderán los cambios sin guardar. ¿Continuar?')) {
      if (archivo.current) archivo.current.value = '';
      return;
    }
    const datosForm = new FormData();
    datosForm.append('archivo', f);
    setError(null);
    try {
      const r = await api.subir<ReglasOperacion>(`/operaciones/${op.id}/reglas/excel`, datosForm);
      aplicar(r);
      setMensaje(r.advertencias.length
        ? { tipo: 'aviso', titulo: 'Reglas importadas. Algunas filas se ignoraron:', lista: r.advertencias }
        : { tipo: 'exito', titulo: 'Reglas importadas.', lista: [] });
      await recargar(op.id);
    } catch (e) {
      setError(e);
    } finally {
      if (archivo.current) archivo.current.value = '';
    }
  };

  const vistos = datos.estadosVistos;
  const faltan = useMemo(() => vistos.filter((v) => !reglas.estados.some((e) => e.nombre.trim().toLowerCase() === v.toLowerCase())),
    [vistos, reglas.estados]);

  return (
    <>
      <Seccion titulo="Reglas por estado"
        descripcion="Alerta si el agente lleva más del tiempo límite en ese estado. El nombre se escribe como en Wolkvox (no importan mayúsculas ni tildes)."
        acciones={<Button variant="default" leftSection={<IconPlus size={16} />} onClick={() => agregar('estados')}>Agregar estado</Button>}>
        <TablaReglas reglas={reglas.estados} titulo="Estado" ejemplo="Ej. Break"
          alCambiar={(i, c) => cambiar('estados', i, c)} alQuitar={(i) => quitar('estados', i)} />
        {!vistos.length
          ? <Text size="sm" c="dimmed">Cuando corra el primer reporte, aquí aparecerán los estados que llegan de Wolkvox para agregarlos con un clic.</Text>
          : !faltan.length
            ? <Text size="sm" c="dimmed">Todos los estados que llegaron de Wolkvox ya tienen regla.</Text>
            : (
              <Stack gap={6}>
                <Text size="sm" c="dimmed">Estados que llegaron de Wolkvox en el último reporte (clic para agregar):</Text>
                <Group gap={6}>
                  {faltan.map((v) => <Button key={v} size="compact-sm" variant="light" radius="xl" onClick={() => agregar('estados', v)}>+ {v}</Button>)}
                </Group>
              </Stack>
            )}
      </Seccion>
      <Seccion titulo="Reglas por métrica acumulada (opcional)" descripcion="Tiempos acumulados del día que entrega Wolkvox, como acw_time."
        acciones={<Button variant="default" leftSection={<IconPlus size={16} />} onClick={() => agregar('metricas', '', 30)}>Agregar métrica</Button>}>
        <TablaReglas reglas={reglas.metricas} titulo="Métrica" ejemplo="Ej. acw_time" sugerencias={METRICAS_WOLKVOX}
          alCambiar={(i, c) => cambiar('metricas', i, c)} alQuitar={(i) => quitar('metricas', i)} />
      </Seccion>
      {mensaje && <Mensaje tipo={mensaje.tipo} titulo={mensaje.titulo} lista={mensaje.lista} />}
      {error !== null && <CajaError error={error} />}
      <Seccion descripcion="Puedes descargar las reglas, editarlas en Excel y volver a subirlas. Importar reemplaza las reglas actuales.">
        <Group>
          <Button loading={guardando} onClick={guardar}>Guardar reglas</Button>
          <Text size="sm" c={sucio ? 'orange' : 'dimmed'} fw={sucio ? 600 : undefined}>{sucio ? '● Cambios sin guardar' : 'Todo guardado'}</Text>
          <Button component="a" variant="default" leftSection={<IconDownload size={16} />} href={urlDescarga(`/operaciones/${op.id}/reglas/excel`)}>Descargar en Excel</Button>
          <Button variant="default" leftSection={<IconUpload size={16} />} onClick={() => archivo.current?.click()}>Importar desde Excel</Button>
          <input ref={archivo} type="file" accept=".xlsx,.xls" hidden onChange={(e) => importar(e.currentTarget.files?.[0])} />
        </Group>
      </Seccion>
    </>
  );
}

function TablaReglas({ reglas, titulo, ejemplo, sugerencias, alCambiar, alQuitar }: {
  reglas: Regla[]; titulo: string; ejemplo: string; sugerencias?: string[];
  alCambiar: (i: number, cambio: Partial<Regla>) => void; alQuitar: (i: number) => void;
}) {
  if (!reglas.length) return <Text size="sm" c="dimmed">No hay reglas. Usa el botón "Agregar".</Text>;
  return (
    <Tabla columnas={['Activa', titulo, 'Límite (minutos)', 'Equivale a', 'Notas', '']} anchoMinimo={760}>
      {reglas.map((r, i) => (
        <Table.Tr key={i} className={r.activa ? undefined : 'fila-inactiva'}>
          <Table.Td w={60}><Checkbox aria-label="Activa" checked={r.activa} onChange={(e) => alCambiar(i, { activa: e.currentTarget.checked })} /></Table.Td>
          <Table.Td>
            {sugerencias
              ? <Autocomplete aria-label={titulo} placeholder={ejemplo} maxLength={100} data={sugerencias} value={r.nombre}
                onChange={(v) => alCambiar(i, { nombre: v })} />
              : <TextInput aria-label={titulo} placeholder={ejemplo} maxLength={100} value={r.nombre}
                onChange={(e) => alCambiar(i, { nombre: e.currentTarget.value })} />}
          </Table.Td>
          <Table.Td w={140}>
            <NumberInput aria-label="Límite en minutos" min={0.01} max={1440} step={0.5} decimalScale={2} value={r.minutos}
              onChange={(v) => alCambiar(i, { minutos: typeof v === 'number' ? v : Number(v) || 0 })} />
          </Table.Td>
          <Table.Td w={100} c="dimmed" className="mono">{minutosAHora(r.minutos)}</Table.Td>
          <Table.Td><TextInput aria-label="Notas" maxLength={500} value={r.notas ?? ''} onChange={(e) => alCambiar(i, { notas: e.currentTarget.value })} /></Table.Td>
          <Table.Td w={50}>
            <ActionIcon variant="subtle" color="red" aria-label="Quitar regla" title="Quitar regla" onClick={() => alQuitar(i)}><IconX size={16} /></ActionIcon>
          </Table.Td>
        </Table.Tr>
      ))}
    </Tabla>
  );
}
