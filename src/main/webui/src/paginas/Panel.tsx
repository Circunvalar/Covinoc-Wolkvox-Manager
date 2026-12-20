import { useState } from 'react';
import { Anchor, Badge, Button, Card, Group, Paper, Progress, Stack, Text, Title } from '@mantine/core';
import { IconDownload, IconPlayerPlay, IconPlus } from '@tabler/icons-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api, textoError } from '../api/cliente';
import { DIVISIONES, type Operacion, type ResultadoReporte as Resultado } from '../api/tipos';
import { aviso } from '../componentes/avisos';
import { CajaError, Cargando, InsigniaActiva, InsigniaEstado } from '../componentes/Mensajes';
import { Datos, Encabezado } from '../componentes/Pagina';
import { fechaHora, hora } from '../lib/formato';
import { ResultadoReporte } from './operacion/alertas/ResultadoReporte';

/** Panel principal: las operaciones agrupadas por división, con sus campañas y sus alertas. */
export function Panel() {
  const consulta = useQuery({
    queryKey: ['operaciones'],
    queryFn: () => api.get<Operacion[]>('/operaciones'),
    refetchInterval: 30000, // se actualiza sola para ver los reportes automáticos
  });
  const [resultado, setResultado] = useState<Resultado | null>(null);

  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) return <CajaError error={consulta.error} />;
  const operaciones = consulta.data;

  const encabezado = (
    <Encabezado
      titulo="Operaciones"
      descripcion="Cada operación tiene su servidor y token de Wolkvox, sus campañas, sus exportes y sus alertas a Teams."
      acciones={<Button component={Link} to="/nueva" leftSection={<IconPlus size={16} />}>Nueva operación</Button>}
    />
  );

  if (!operaciones.length) {
    return (
      <Stack>
        {encabezado}
        <Card withBorder padding="xl">
          <Stack align="center" gap="sm">
            <Title order={3}>Todavía no hay operaciones</Title>
            <Text c="dimmed">Crea la primera con el servidor y el token de Wolkvox de tu operación.</Text>
            <Button component={Link} to="/nueva">Crear la primera operación</Button>
          </Stack>
        </Card>
      </Stack>
    );
  }

  const totalCampanas = operaciones.reduce((s, o) => s + o.campanas.total, 0);
  const exportadas = operaciones.reduce((s, o) => s + o.campanas.exportadasHoy, 0);
  const alertasActivas = operaciones.filter((o) => o.activa).length;

  return (
    <Stack gap="lg">
      {encabezado}
      <div className="grilla-cifras">
        <Cifra titulo="Operaciones" valor={operaciones.length} />
        <Cifra titulo="Campañas registradas" valor={totalCampanas} />
        <Cifra titulo="Exportadas hoy" valor={`${exportadas} / ${totalCampanas}`}
          progreso={totalCampanas ? (exportadas / totalCampanas) * 100 : 0} />
        <Cifra titulo="Con alertas activas" valor={`${alertasActivas} / ${operaciones.length}`} />
      </div>
      {resultado && <ResultadoReporte r={resultado} />}
      {[...DIVISIONES, null].map((division) => {
        const lista = operaciones.filter((o) => (o.division ?? null) === division);
        if (!lista.length) return null;
        return (
          <Stack key={division ?? 'sin'} gap="sm">
            <Group gap="sm" align="baseline">
              <Title order={2}>{division ?? 'Sin división'}</Title>
              <Text c="dimmed" size="sm">
                {division ? `${lista.length} operación(es)` : 'Elige su división en "Datos de la operación"'}
              </Text>
            </Group>
            <div className="grilla-tarjetas">
              {lista.map((op) => <TarjetaOperacion key={op.id} op={op} alGenerar={setResultado} />)}
            </div>
          </Stack>
        );
      })}
    </Stack>
  );
}

function Cifra({ titulo, valor, progreso }: { titulo: string; valor: string | number; progreso?: number }) {
  return (
    <Paper withBorder p="md" radius="md">
      <Text size="xs" c="dimmed" tt="uppercase" fw={700}>{titulo}</Text>
      <Text fz={28} fw={700} lh={1.2}>{valor}</Text>
      {progreso !== undefined && <Progress value={progreso} mt="xs" size="sm" color="teal" aria-label={titulo} />}
    </Paper>
  );
}

/** Lo que le falta a la operación para que las alertas funcionen bien. */
export function pendientesAlertas(op: Operacion): string[] {
  const p: string[] = [];
  if (!op.agentesPlanta && op.plantaOrigen !== 'BASE_DATOS') p.push('Planta activa sin cargar');
  if (!op.skillsSeleccionadas.length) p.push('Sin skills seleccionadas (se reporta todo)');
  if (op.enviarTeams && !op.tieneWebhook) p.push('Sin enlace de Teams');
  if (!op.reglasActivas) p.push('Sin reglas activas');
  if (!op.division) p.push('Sin división');
  else if (!op.vehiculo) p.push('Sin vehículo');
  return p;
}

function TarjetaOperacion({ op, alGenerar }: { op: Operacion; alGenerar: (r: Resultado) => void }) {
  const cliente = useQueryClient();
  const generar = useMutation({
    mutationFn: () => api.post<Resultado>(`/operaciones/${op.id}/reportes`),
    onSuccess: (r) => {
      alGenerar(r);
      cliente.invalidateQueries({ queryKey: ['operaciones'] });
    },
    onError: (e) => aviso(textoError(e), 'error'),
  });
  const pendientes = pendientesAlertas(op);
  const ultimo = op.ultimoReporte;
  const { total, exportadasHoy } = op.campanas;

  return (
    <Card withBorder padding="lg" radius="md">
      <Stack gap="sm">
        <Group justify="space-between" wrap="nowrap" align="flex-start">
          <Anchor component={Link} to={`/operacion/${op.id}`} fw={700} fz="lg" lh={1.3}>{op.nombre}</Anchor>
          <InsigniaActiva activa={op.activa} />
        </Group>
        {op.division && <Text size="xs" c="dimmed">{op.division}{op.vehiculo ? ` · ${op.vehiculo}` : ''} · servidor {op.servidorWolkvox}</Text>}

        <div>
          <Group justify="space-between" mb={4}>
            <Text size="sm" fw={600}>Exportes de hoy</Text>
            <Text size="sm" c={total && exportadasHoy === total ? 'teal' : 'dimmed'}>
              {total ? `${exportadasHoy} de ${total} campañas` : 'Sin campañas registradas'}
            </Text>
          </Group>
          <Progress value={total ? (exportadasHoy / total) * 100 : 0} color="teal" size="sm" aria-label="Exportes de hoy" />
        </div>

        <Datos filas={[
          ['Alertas', op.activa ? `cada ${op.periodicidadMinutos} min · próximo ${hora(op.proximoReporte)}` : 'apagadas'],
          ['Último reporte', ultimo
            ? <Group gap={6}><InsigniaEstado estado={ultimo.estado} /><Text size="sm">{fechaHora(ultimo.inicio)} · {ultimo.alertas} alerta(s)</Text></Group>
            : 'sin reportes todavía'],
          ['Skills', op.skillsSeleccionadas.length ? op.skillsSeleccionadas.join(', ') : 'todas'],
          ['Perfil', op.perfilActivo ?? '—'],
        ]} />

        {ultimo?.estado === 'ERROR' && ultimo.motivoError && <Text size="sm" c="red">{ultimo.motivoError}</Text>}
        {pendientes.length > 0 && (
          <Group gap={6}>{pendientes.map((p) => <Badge key={p} color="yellow" variant="light" size="sm">{p}</Badge>)}</Group>
        )}

        <Group gap="xs" mt="xs">
          <Button component={Link} to={`/operacion/${op.id}`} size="xs">Abrir</Button>
          <Button component={Link} to={`/operacion/${op.id}/exportes`} size="xs" variant="light"
            leftSection={<IconDownload size={14} />}>Exportes</Button>
          <Button size="xs" variant="default" leftSection={<IconPlayerPlay size={14} />}
            loading={generar.isPending} onClick={() => generar.mutate()}>Reporte de alertas</Button>
        </Group>
      </Stack>
    </Card>
  );
}
