import { useState } from 'react';
import { Badge, Button, Group, NumberInput, Select, Stack, Table, Text, Textarea } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../../../api/cliente';
import type { AgenteDelDia, Excepcion, NuevaExcepcion, ReglasOperacion, TipoExcepcion } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { confirmar } from '../../../componentes/confirmar';
import { CajaError, Cargando } from '../../../componentes/Mensajes';
import { Seccion } from '../../../componentes/Pagina';
import { Tabla } from '../../../componentes/Tabla';
import { hora } from '../../../lib/formato';
import { useOperacion } from '../contexto';

export const NOMBRES_EXCEPCION: Record<TipoExcepcion, string> = {
  AMPLIAR_LIMITE: 'Ampliar el límite de una regla',
  EXCLUIR_REGLA: 'No alertar una regla',
  EXCLUIR_TIEMPOS: 'No alertar ningún tiempo',
  EXCLUIR_DESCONEXIONES: 'No avisar desconexiones',
};

/** Texto corto de lo que hace una excepción. */
export function detalleExcepcion(e: Excepcion): string {
  switch (e.tipo) {
    case 'AMPLIAR_LIMITE': return `${e.regla}: hasta ${Math.round((e.nuevoLimiteSeg ?? 0) / 60)} min`;
    case 'EXCLUIR_REGLA': return `Sin alertas de ${e.regla}`;
    case 'EXCLUIR_TIEMPOS': return 'Sin alertas de tiempos';
    default: return 'Sin avisos de desconexión';
  }
}

/** Excepciones del día: permisos puntuales de un agente que valen solo hoy. */
export function Excepciones() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'excepciones'],
    queryFn: () => api.get<Excepcion[]>(`/operaciones/${op.id}/excepciones`),
  });
  return (
    <>
      <Seccion titulo="Excepciones del día"
        descripcion="Permisos puntuales de un agente que valen solo por hoy: ampliar el límite de una regla, no alertar una regla, no alertar ningún tiempo o no avisar sus desconexiones. Mañana dejan de aplicar solas. Todas piden un motivo y quedan registradas con quién las creó.">
        <FormularioExcepcion />
      </Seccion>
      <Seccion titulo="Excepciones de hoy">
        {consulta.isPending && <Cargando />}
        {consulta.isError && <CajaError error={consulta.error} />}
        {consulta.data && consulta.data.length === 0 && <Text size="sm" c="dimmed">No hay excepciones hoy en esta operación.</Text>}
        {consulta.data && consulta.data.length > 0 && <ListaExcepciones lista={consulta.data} />}
      </Seccion>
    </>
  );
}

function ListaExcepciones({ lista }: { lista: Excepcion[] }) {
  const op = useOperacion();
  const cliente = useQueryClient();
  const [ocupado, setOcupado] = useState<number | null>(null);

  const desactivar = async (e: Excepcion) => {
    if (!await confirmar('Desactivar excepción',
      `${e.agenteNombre ?? e.agenteId}: "${detalleExcepcion(e)}" deja de aplicar desde el próximo reporte.`,
      { textoBoton: 'Desactivar', peligro: true })) return;
    setOcupado(e.id);
    try {
      await api.post(`/operaciones/${op.id}/excepciones/${e.id}/desactivar`);
      await cliente.invalidateQueries({ queryKey: ['operacion', op.id, 'excepciones'] });
      aviso('Excepción desactivada.', 'exito');
    } catch (err) {
      aviso(textoError(err), 'error');
    } finally {
      setOcupado(null);
    }
  };

  return (
    <Tabla columnas={['Agente', 'Excepción', 'Motivo', 'Creada', 'Estado', '']} anchoMinimo={820}>
      {lista.map((e) => (
        <Table.Tr key={e.id}>
          <Table.Td><Text size="sm" fw={550}>{e.agenteNombre ?? e.agenteId}</Text><Text size="xs" c="dimmed">ID {e.agenteId}</Text></Table.Td>
          <Table.Td>{detalleExcepcion(e)}</Table.Td>
          <Table.Td><Text size="sm" maw={280}>{e.motivo}</Text></Table.Td>
          <Table.Td><Text size="sm">{hora(e.creadaEn)}</Text><Text size="xs" c="dimmed">{e.creadaPor}</Text></Table.Td>
          <Table.Td>
            {e.activa
              ? <Badge color="teal" variant="light">Activa</Badge>
              : <Badge color="gray" variant="light" title={`${e.desactivadaPor ?? ''} ${hora(e.desactivadaEn)}`}>Desactivada</Badge>}
          </Table.Td>
          <Table.Td>
            {e.activa && (
              <Button size="xs" variant="subtle" color="red" loading={ocupado === e.id} onClick={() => desactivar(e)}>Desactivar</Button>
            )}
          </Table.Td>
        </Table.Tr>
      ))}
    </Tabla>
  );
}

const VACIA: NuevaExcepcion = { agenteId: '', agenteNombre: null, tipo: null, regla: null, nuevoLimiteMinutos: null, motivo: '' };

function FormularioExcepcion() {
  const op = useOperacion();
  const cliente = useQueryClient();
  const [datos, setDatos] = useState<NuevaExcepcion>(VACIA);
  const [guardando, setGuardando] = useState(false);
  const agentes = useQuery({
    queryKey: ['operacion', op.id, 'agentes-del-dia'],
    queryFn: () => api.get<AgenteDelDia[]>(`/operaciones/${op.id}/agentes-del-dia`),
    staleTime: 5 * 60_000,
  });
  const reglas = useQuery({
    queryKey: ['operacion', op.id, 'reglas'],
    queryFn: () => api.get<ReglasOperacion>(`/operaciones/${op.id}/reglas`),
  });

  const conRegla = datos.tipo === 'AMPLIAR_LIMITE' || datos.tipo === 'EXCLUIR_REGLA';
  const nombresReglas = [...(reglas.data?.estados ?? []), ...(reglas.data?.metricas ?? [])]
    .filter((r) => r.activa).map((r) => ({ value: r.nombre, label: `${r.nombre} (${r.minutos} min)` }));
  const opcionesAgentes = (agentes.data ?? []).map((a) => ({
    value: a.agenteId, label: `${a.nombre}${a.documento ? ` · ${a.documento}` : ''} · ID ${a.agenteId}`,
  }));
  const cambiar = (parcial: Partial<NuevaExcepcion>) => setDatos((d) => ({ ...d, ...parcial }));

  const guardar = async () => {
    setGuardando(true);
    try {
      await api.post(`/operaciones/${op.id}/excepciones`, {
        ...datos,
        regla: conRegla ? datos.regla : null,
        nuevoLimiteMinutos: datos.tipo === 'AMPLIAR_LIMITE' ? datos.nuevoLimiteMinutos : null,
      });
      await cliente.invalidateQueries({ queryKey: ['operacion', op.id, 'excepciones'] });
      setDatos(VACIA);
      aviso('Excepción creada. Aplica desde el próximo reporte.', 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setGuardando(false);
    }
  };

  return (
    <Stack gap="sm">
      <Group grow align="flex-start" wrap="wrap">
        <Select label="Agente" placeholder={agentes.isPending ? 'Consultando los agentes de hoy…' : 'Busca por nombre o ID'}
          searchable data={opcionesAgentes} value={datos.agenteId || null} miw={260}
          nothingFoundMessage="No ha salido conectado hoy en los reportes"
          error={agentes.isError ? `No se pudieron traer los agentes de hoy: ${textoError(agentes.error)}` : undefined}
          onChange={(v) => cambiar({ agenteId: v ?? '', agenteNombre: agentes.data?.find((a) => a.agenteId === v)?.nombre ?? null })} />
        <Select label="Tipo de excepción" placeholder="Elige" miw={220}
          data={Object.entries(NOMBRES_EXCEPCION).map(([value, label]) => ({ value, label }))}
          value={datos.tipo} onChange={(v) => cambiar({ tipo: v as TipoExcepcion | null })} />
      </Group>
      {conRegla && (
        <Group grow align="flex-start" wrap="wrap">
          <Select label="Regla" placeholder="Elige la regla" data={nombresReglas} value={datos.regla} miw={220}
            onChange={(v) => cambiar({ regla: v })} />
          {datos.tipo === 'AMPLIAR_LIMITE'
            ? <NumberInput label="Nuevo límite (minutos)" min={1} max={1440} value={datos.nuevoLimiteMinutos ?? ''} miw={160}
                onChange={(v) => cambiar({ nuevoLimiteMinutos: typeof v === 'number' ? v : null })} />
            : <div />}
        </Group>
      )}
      <Textarea label="Motivo" placeholder="Por qué se autoriza (queda en el registro)" autosize minRows={2} maxLength={300}
        value={datos.motivo} onChange={(e) => cambiar({ motivo: e.currentTarget.value })} />
      <Group justify="flex-end">
        <Button leftSection={<IconPlus size={16} />} loading={guardando} onClick={guardar}
          disabled={!datos.agenteId || !datos.tipo || !datos.motivo.trim()}>Crear excepción</Button>
      </Group>
    </Stack>
  );
}
