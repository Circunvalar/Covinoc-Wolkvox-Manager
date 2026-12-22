import { useState } from 'react';
import { Badge, Button, Group, Stack, Table, Text, Textarea } from '@mantine/core';
import { IconBan, IconShieldCheck } from '@tabler/icons-react';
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
  PENDIENTE: ['En revisión', 'orange'],
  APROBADA: ['Excepción aprobada', 'teal'],
  DENEGADA: ['Excepción denegada', 'red'],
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
    <Seccion titulo="Desconexiones en revisión hoy"
      descripcion="Cada reporte guarda quién aparece conectado en el tiempo real de Wolkvox. Si alguien que ya se conectó hoy no aparece en un reporte, está desconectado desde el último reporte en que salió, y se notifica en la tarjeta de Teams, en su bloque de desconexiones. Si no aparece en 3 reportes seguidos (sin importar el tiempo entre ellos), pasa a revisión (aquí y en la campana) y deja de notificarse hasta que lo revises. Si apruebas la excepción, no se vuelve a notificar en el día. Si la deniegas, se sigue notificando en cada reporte mientras siga desconectado. Si se reconecta y vuelve a desconectarse, es un caso nuevo.">
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {consulta.data && consulta.data.length === 0 && <Text size="sm" c="dimmed">No hay desconexiones de 3 reportes seguidos hoy en esta operación.</Text>}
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

  const denegar = async (d: Desconexion) => {
    if (!await confirmar('Denegar excepción',
      `${d.agenteNombre ?? d.agenteId} se seguirá notificando en cada reporte de hoy mientras siga desconectado${d.coordinador ? `, etiquetando a ${d.coordinador}` : ''}. No se envía nada en este momento: sale desde el siguiente reporte.`,
      { textoBoton: 'Denegar', peligro: true })) return;
    setOcupado(d.id);
    try {
      await api.post(`/operaciones/${op.id}/desconexiones/${d.id}/denegar`);
      aviso('Excepción denegada. Se notificará desde el siguiente reporte.', 'exito');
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
            aviso('Excepción aprobada. No se volverá a notificar hoy.', 'exito');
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
                  <Button size="xs" color="red" variant="light" leftSection={<IconBan size={14} />} loading={ocupado === d.id} disabled={ocupado !== null && ocupado !== d.id}
                    onClick={() => denegar(d)}>Denegar excepción</Button>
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
        {d.agenteNombre ?? d.agenteId} está desconectado desde las {hora(d.desde)}. Al aprobar, no se vuelve a notificar
        en Teams ni a pasar a revisión por hoy.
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
