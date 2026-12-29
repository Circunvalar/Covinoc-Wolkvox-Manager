import { useEffect, useState } from 'react';
import { Badge, Button, Checkbox, Group, Select, Stack, Table, Text, TextInput } from '@mantine/core';
import { IconRefresh, IconUpload } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../../api/cliente';
import type { EstadoCargueOperacion, FilaBitacora, SolicitudCargue, VistaBase } from '../../api/tipos';
import { aviso } from '../../componentes/avisos';
import { CampoRuta } from '../../componentes/ExploradorCarpetas';
import { CajaError, Cargando, Mensaje } from '../../componentes/Mensajes';
import { Seccion } from '../../componentes/Pagina';
import { Tabla } from '../../componentes/Tabla';
import { useCampanas } from './consultasCampanas';
import { useOperacion } from './contexto';

interface Eleccion { marcada: boolean; campanaId: string | null; horaInicio: string; horaFinal: string }

const COLOR_ESTADO: Record<string, string> = { EN_COLA: 'gray', CARGANDO: 'blue', CARGADA: 'green', REVISAR: 'orange', ERROR: 'red' };
const TEXTO_ESTADO: Record<string, string> = { EN_COLA: 'En cola', CARGANDO: 'Cargando', CARGADA: 'Cargada', REVISAR: 'Revisar', ERROR: 'Error' };

export function InsigniaCargue({ fila }: { fila: FilaBitacora }) {
  const avance = fila.estadoCargue === 'CARGANDO' || fila.estadoCargue === 'EN_COLA'
    ? ` · bloque ${Math.min(fila.bloquesConfirmados + 1, fila.bloquesTotal)} de ${fila.bloquesTotal}` : '';
  return <Badge variant="light" color={COLOR_ESTADO[fila.estadoCargue]}>{TEXTO_ESTADO[fila.estadoCargue]}{avance}</Badge>;
}

/** Cargue de listas: lee la carpeta de bases de la operación, valida cada .csv y las carga a Wolkvox. */
export function Cargue() {
  const op = useOperacion();
  const cliente = useQueryClient();
  const clave = ['operacion', op.id, 'cargue'];
  const consulta = useQuery({
    queryKey: clave,
    queryFn: () => api.get<EstadoCargueOperacion>(`/operaciones/${op.id}/cargue`),
    refetchInterval: (q) => {
      const d = q.state.data;
      return d && (d.cargando || d.filasHoy.some((f) => f.estadoCargue === 'EN_COLA' || f.estadoCargue === 'CARGANDO')) ? 5000 : false;
    },
  });
  const campanas = useCampanas(op.id);
  const [carpeta, setCarpeta] = useState('');
  const [guardandoCarpeta, setGuardandoCarpeta] = useState(false);
  const [elecciones, setElecciones] = useState<Record<string, Eleccion>>({});
  const [cargando, setCargando] = useState(false);
  const [errores, setErrores] = useState<string[]>([]);

  // Se llena con la guardada solo si la persona no ha escrito nada
  useEffect(() => { if (consulta.data?.carpeta) setCarpeta((c) => c || consulta.data!.carpeta!); }, [consulta.data?.carpeta]);

  const eleccion = (archivo: string): Eleccion => elecciones[archivo] ?? { marcada: false, campanaId: null, horaInicio: '08:00', horaFinal: '17:00' };
  const cambiar = (archivo: string, cambio: Partial<Eleccion>) =>
    setElecciones((e) => ({ ...e, [archivo]: { ...eleccion(archivo), ...cambio } }));

  const guardarCarpeta = async () => {
    setGuardandoCarpeta(true);
    try {
      cliente.setQueryData(clave, await api.put<EstadoCargueOperacion>(`/operaciones/${op.id}/cargue/carpeta`, { carpeta }));
      aviso('Carpeta de bases guardada.', 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setGuardandoCarpeta(false);
    }
  };

  const bases = consulta.data?.bases ?? [];
  const marcadas = bases.filter((b) => eleccion(b.archivo).marcada);

  const cargar = async () => {
    const sinCampana = marcadas.filter((b) => !eleccion(b.archivo).campanaId);
    if (sinCampana.length) {
      setErrores(sinCampana.map((b) => `${b.archivo}: escoge la campaña.`));
      return;
    }
    const pedido: SolicitudCargue[] = marcadas.map((b) => {
      const e = eleccion(b.archivo);
      return { archivo: b.archivo, campanaId: Number(e.campanaId), horaInicio: e.horaInicio, horaFinal: e.horaFinal };
    });
    setCargando(true);
    setErrores([]);
    try {
      cliente.setQueryData(clave, await api.post<EstadoCargueOperacion>(`/operaciones/${op.id}/cargue`, { bases: pedido }));
      setElecciones({});
      aviso(`${pedido.length} base(s) en cola de cargue.`, 'exito');
      cliente.invalidateQueries({ queryKey: ['operacion', op.id, 'campanas'] });
    } catch (e) {
      const err = e as { errores?: string[] };
      setErrores(err.errores?.length ? err.errores : [textoError(e)]);
    } finally {
      setCargando(false);
    }
  };

  const opcionesPara = (b: VistaBase) => (campanas.data ?? [])
    .filter((c) => (b.formato === 'PREVIEW') === (c.tipo === 'preview'))
    .map((c) => ({ value: String(c.id), label: `${c.campaignId} · ${c.nombre}` }));

  return (
    <Stack gap="lg">
      <Seccion titulo="Carpeta de bases"
        descripcion="La carpeta de este computador donde quedan las bases .csv de esta operación. Se leen todas las que tenga.">
        <Group align="flex-end" gap="xs">
          <div className="flex-1"><CampoRuta etiqueta="Carpeta" valor={carpeta} onCambio={setCarpeta} /></div>
          <Button loading={guardandoCarpeta} disabled={!carpeta.trim() || carpeta === (consulta.data?.carpeta ?? '')} onClick={guardarCarpeta}>Guardar</Button>
        </Group>
      </Seccion>

      <Seccion titulo="Bases de la carpeta"
        descripcion="Cada base se revisa antes de cargar: separador ;, sin comillas ni espacios junto al ;, encabezado exacto y una sola troncal. Las que tengan problemas no se pueden cargar."
        acciones={<Button variant="default" leftSection={<IconRefresh size={16} />} loading={consulta.isFetching} onClick={() => consulta.refetch()}>Volver a leer</Button>}>
        {consulta.isPending && <Cargando texto="Leyendo y revisando las bases…" />}
        {consulta.isError && <CajaError error={consulta.error} />}
        {consulta.data?.aviso && <Text size="sm" c="dimmed">{consulta.data.aviso}</Text>}
        {bases.length > 0 && (
          <Tabla anchoMinimo={980} columnas={['', 'Base', 'Registros', 'Troncal', 'Revisión', 'Campaña', 'Inicio', 'Final']}>
            {bases.map((b) => {
              const e = eleccion(b.archivo);
              return (
                <Table.Tr key={b.archivo}>
                  <Table.Td><Checkbox aria-label={`Elegir ${b.archivo}`} disabled={!b.cargable} checked={e.marcada}
                    onChange={(ev) => cambiar(b.archivo, { marcada: ev.currentTarget.checked })} /></Table.Td>
                  <Table.Td><Text size="sm" fw={600}>{b.archivo}</Text>
                    {b.formato && <Text size="xs" c="dimmed">{b.formato === 'PREVIEW' ? 'Preview' : 'Predictiva'} · {b.bloques} envío(s)</Text>}</Table.Td>
                  <Table.Td className="numero">{b.registros.toLocaleString('es-CO')}</Table.Td>
                  <Table.Td>{b.troncal || '—'}</Table.Td>
                  <Table.Td miw={b.cargable ? undefined : 300} colSpan={b.cargable ? 1 : 4}>
                    {b.cargable
                      ? <Badge color="green" variant="light">Lista</Badge>
                      : <ul className="problemas-base">{b.motivos.map((m, i) => <li key={i}>{m}</li>)}</ul>}
                  </Table.Td>
                  {b.cargable && <><Table.Td miw={220}>
                    <Select size="xs" placeholder="Campaña" disabled={!b.cargable} data={opcionesPara(b)} value={e.campanaId}
                      searchable onChange={(v) => cambiar(b.archivo, { campanaId: v, marcada: v ? true : e.marcada })} />
                  </Table.Td>
                  <Table.Td><TextInput size="xs" type="time" aria-label="Hora de inicio" disabled={!b.cargable} value={e.horaInicio}
                    onChange={(ev) => cambiar(b.archivo, { horaInicio: ev.currentTarget.value })} /></Table.Td>
                  <Table.Td><TextInput size="xs" type="time" aria-label="Hora final" disabled={!b.cargable} value={e.horaFinal}
                    onChange={(ev) => cambiar(b.archivo, { horaFinal: ev.currentTarget.value })} /></Table.Td></>}
                </Table.Tr>
              );
            })}
          </Tabla>
        )}
        {errores.length > 0 && <Mensaje tipo="error" titulo="No se cargó nada" lista={errores} />}
        {bases.length > 0 && (
          <Group justify="flex-end">
            <Button leftSection={<IconUpload size={16} />} disabled={marcadas.length === 0} loading={cargando} onClick={cargar}>
              Cargar seleccionadas ({marcadas.length})
            </Button>
          </Group>
        )}
      </Seccion>

      <Seccion titulo="Hoy en esta operación"
        descripcion="Las bases cargadas hoy por la app. Se envían en bloques de 10.000 con una pausa entre cada uno; si Wolkvox no confirma un bloque, queda en Revisar para no duplicar registros.">
        {(consulta.data?.filasHoy.length ?? 0) === 0
          ? <Text size="sm" c="dimmed">Aún no hay cargues hoy.</Text>
          : (
            <Tabla anchoMinimo={820} columnas={['Campaña', 'Lista', 'Horario', 'Registros', 'Troncal', 'Estado']}>
              {consulta.data!.filasHoy.map((f) => (
                <Table.Tr key={f.id}>
                  <Table.Td fw={700}>{f.campaignId}<Text size="xs" c="dimmed">{f.nombreCampana}</Text></Table.Td>
                  <Table.Td>{f.nombreLista}</Table.Td>
                  <Table.Td>{f.horaInicio} – {f.horaFinal}</Table.Td>
                  <Table.Td className="numero">{f.registrosCargados.toLocaleString('es-CO')}</Table.Td>
                  <Table.Td>{f.troncal}</Table.Td>
                  <Table.Td><InsigniaCargue fila={f} />{f.mensaje && <Text size="xs" c="dimmed" maw={360}>{f.mensaje}</Text>}</Table.Td>
                </Table.Tr>
              ))}
            </Tabla>
          )}
      </Seccion>
    </Stack>
  );
}
