import { useState } from 'react';
import { Badge, Button, Group, Stack, Table, Text, Textarea } from '@mantine/core';
import { IconBrandTeams, IconShieldCheck } from '@tabler/icons-react';
import { modals } from '@mantine/modals';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../../../api/cliente';
import type { Desconexion, EstadoDesconexion } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { confirmar } from '../../../componentes/confirmar';
import { CajaError, Cargando } from '../../../componentes/Mensajes';
import { Seccion } from '../../../componentes/Pagina';
import { Tabla } from '../../../componentes/Tabla';
import { hora } from '../../../lib/formato';
import { useOperacion } from '../contexto';

const ESTADOS: Record<EstadoDesconexion, [string, string]> = {
  PENDIENTE: ['Por revisar', 'orange'],
  APROBADA: ['Excepción aprobada', 'teal'],
  REPORTADA: ['Reportada a Teams', 'cobalto'],
};

/** Desconexiones largas de hoy y la decisión del analista sobre cada una. */
export function Desconexiones() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'desconexiones'],
    queryFn: () => api.get<Desconexion[]>(`/operaciones/${op.id}/desconexiones`),
    refetchInterval: 60_000,
  });
  return (
    <Seccion titulo="Desconexiones de hoy"
      descripcion="En cada reporte se compara la planta del día (reporte Login - Logout de Wolkvox) con los agentes conectados en tiempo real. Quien no está conectado y lleva 30 minutos o más desde su última salida queda aquí para revisar, una sola vez por desconexión. Puedes aprobar una excepción con su motivo o reportarlo a Teams etiquetando a su coordinador.">
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {consulta.data && consulta.data.length === 0 && <Text size="sm" c="dimmed">No hay desconexiones largas hoy en esta operación.</Text>}
      {consulta.data && consulta.data.length > 0 && <ListaDesconexiones lista={consulta.data} />}
    </Seccion>
  );
}

function ListaDesconexiones({ lista }: { lista: Desconexion[] }) {
  const op = useOperacion();
  const cliente = useQueryClient();
  const [ocupado, setOcupado] = useState<number | null>(null);

  const refrescar = () => Promise.all([
    cliente.invalidateQueries({ queryKey: ['operacion', op.id, 'desconexiones'] }),
    cliente.invalidateQueries({ queryKey: ['operacion', op.id, 'excepciones'] }),
    cliente.invalidateQueries({ queryKey: ['desconexiones-pendientes'] }),
  ]);

  const reportar = async (d: Desconexion) => {
    if (!await confirmar('Reportar a Teams',
      `Se enviará a Teams la desconexión de ${d.agenteNombre ?? d.agenteId} desde las ${hora(d.desde)}${d.coordinador ? `, etiquetando a ${d.coordinador}` : ''}.`,
      { textoBoton: 'Reportar' })) return;
    setOcupado(d.id);
    try {
      await api.post(`/operaciones/${op.id}/desconexiones/${d.id}/reportar`);
      aviso('Desconexión reportada a Teams.', 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      await refrescar();
      setOcupado(null);
    }
  };

  const aprobar = (d: Desconexion) => {
    const id = modals.open({
      title: 'Aprobar excepción',
      children: (
        <FormularioAprobar d={d} alCancelar={() => modals.close(id)}
          alAprobar={async (motivo) => {
            await api.post(`/operaciones/${op.id}/desconexiones/${d.id}/aprobar`, { motivo });
            modals.close(id);
            aviso('Excepción aprobada. No se volverán a avisar sus desconexiones hoy.', 'exito');
            await refrescar();
          }} />
      ),
    });
  };

  return (
    <Tabla columnas={['Agente', 'Desconectado desde', 'Coordinador', 'Estado', '']} anchoMinimo={760}>
      {lista.map((d) => {
        const [texto, color] = ESTADOS[d.estado];
        return (
          <Table.Tr key={d.id}>
            <Table.Td><Text size="sm" fw={550}>{d.agenteNombre ?? d.agenteId}</Text><Text size="xs" c="dimmed">ID {d.agenteId}</Text></Table.Td>
            <Table.Td><Text size="sm">{hora(d.desde)}</Text><Text size="xs" c="dimmed">{d.minutos} min al detectarla</Text></Table.Td>
            <Table.Td>{d.coordinador || <Text span size="sm" c="dimmed">Sin coordinador en la planta</Text>}</Table.Td>
            <Table.Td>
              <Badge color={color} variant="light">{texto}</Badge>
              {d.decididaPor && <Text size="xs" c="dimmed" mt={2}>{d.decididaPor} · {hora(d.decididaEn)}</Text>}
              {d.motivo && <Text size="xs" c="dimmed" maw={240}>{d.motivo}</Text>}
            </Table.Td>
            <Table.Td>
              {d.estado === 'PENDIENTE' && (
                <Group gap="xs" wrap="nowrap" justify="flex-end">
                  <Button size="xs" variant="default" leftSection={<IconShieldCheck size={14} />} disabled={ocupado !== null}
                    onClick={() => aprobar(d)}>Aprobar excepción</Button>
                  <Button size="xs" leftSection={<IconBrandTeams size={14} />} loading={ocupado === d.id} disabled={ocupado !== null && ocupado !== d.id}
                    onClick={() => reportar(d)}>Reportar</Button>
                </Group>
              )}
            </Table.Td>
          </Table.Tr>
        );
      })}
    </Tabla>
  );
}

function FormularioAprobar({ d, alAprobar, alCancelar }: {
  d: Desconexion; alAprobar: (motivo: string) => Promise<void>; alCancelar: () => void;
}) {
  const [motivo, setMotivo] = useState('');
  const [guardando, setGuardando] = useState(false);
  return (
    <Stack>
      <Text size="sm">
        {d.agenteNombre ?? d.agenteId} está desconectado desde las {hora(d.desde)}. Al aprobar, no se reporta a Teams
        y no se vuelven a avisar sus desconexiones por hoy.
      </Text>
      <Textarea label="Motivo" placeholder="Por qué se aprueba (queda en el registro)" autosize minRows={2} maxLength={300}
        value={motivo} onChange={(e) => setMotivo(e.currentTarget.value)} data-autofocus />
      <Group justify="flex-end">
        <Button variant="default" onClick={alCancelar}>Cancelar</Button>
        <Button disabled={!motivo.trim()} loading={guardando} onClick={async () => {
          setGuardando(true);
          try {
            await alAprobar(motivo);
          } catch (e) {
            aviso(textoError(e), 'error');
            setGuardando(false);
          }
        }}>Aprobar</Button>
      </Group>
    </Stack>
  );
}
