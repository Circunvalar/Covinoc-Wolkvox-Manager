import { Anchor, Badge, Card, Group, NavLink as EnlaceMenu, Stack, Text, Title } from '@mantine/core';
import { IconArrowLeft, IconBell, IconDownload, IconListDetails, IconSettings, IconUpload } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { Link, Outlet, useLocation, useParams } from 'react-router';
import { api } from '../../api/cliente';
import type { Operacion } from '../../api/tipos';
import { CajaError, Cargando, InsigniaActiva } from '../../componentes/Mensajes';
import type { ContextoOperacion } from './contexto';

/** Enlace del menú lateral, marcado cuando es la pantalla abierta. */
function Apartado({ to, label, leftSection, rightSection }: { to: string; label: string; leftSection?: ReactNode; rightSection?: ReactNode }) {
  const { pathname } = useLocation();
  const activo = pathname === to || pathname.startsWith(to + '/');
  return <EnlaceMenu component={Link} to={to} label={label} leftSection={leftSection} rightSection={rightSection} active={activo}
    aria-current={activo ? 'page' : undefined} />;
}

const ALERTAS: [string, string][] = [
  ['envio', 'Envío y horario'],
  ['planta', 'Planta activa'],
  ['skills', 'Skills'],
  ['reglas', 'Reglas de tiempo'],
  ['perfiles', 'Perfiles'],
  ['tarjeta', 'Tarjeta de Teams'],
  ['reportes', 'Reportes'],
];

/** Página de una operación: encabezado y menú de apartados a la izquierda. */
export function MarcoOperacion() {
  const id = Number(useParams().id);
  const consulta = useQuery({
    queryKey: ['operacion', id],
    queryFn: () => api.get<Operacion>(`/operaciones/${id}`),
    enabled: Number.isFinite(id),
  });

  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) {
    return (
      <Stack>
        <CajaError error={consulta.error} />
        <Anchor component={Link} to="/">← Volver a las operaciones</Anchor>
      </Stack>
    );
  }
  const op = consulta.data;
  const base = `/operacion/${op.id}`;
  const { total, exportadasHoy } = op.campanas;
  const contexto: ContextoOperacion = { op };

  return (
    <Stack gap="md">
      <Anchor component={Link} to="/" size="sm"><Group gap={4}><IconArrowLeft size={14} />Operaciones</Group></Anchor>
      <Group justify="space-between" align="flex-start" wrap="wrap">
        <Stack gap={4}>
          <Group gap="sm">
            <Title order={1}>{op.nombre}</Title>
            {op.division && <Badge variant="outline">{op.division}</Badge>}
            <InsigniaActiva activa={op.activa} />
          </Group>
          <Text size="sm" c="dimmed">
            Servidor {op.servidorWolkvox} · token {op.tokenOculto}{op.vehiculo ? ` · vehículo ${op.vehiculo}` : ''}
          </Text>
        </Stack>
      </Group>

      <Group align="flex-start" gap="lg" wrap="nowrap">
        <Card withBorder padding="xs" w={250} miw={250} radius="md" className="pegajoso" component="nav" aria-label="Apartados de la operación">
          <Apartado to={`${base}/campanas`} label="Campañas"
            leftSection={<IconListDetails size={18} />} rightSection={<Badge size="sm" variant="light">{total}</Badge>} />
          <Apartado to={`${base}/exportes`} label="Exportes"
            leftSection={<IconDownload size={18} />}
            rightSection={total ? <Badge size="sm" variant="light" color={exportadasHoy === total ? 'teal' : 'yellow'}>{exportadasHoy}/{total}</Badge> : null} />
          <EnlaceMenu label="Alertas a Teams" leftSection={<IconBell size={18} />} defaultOpened childrenOffset={28}
            rightSection={op.activa ? <Badge size="sm" color="teal" variant="light">activas</Badge> : null}>
            {ALERTAS.map(([ruta, titulo]) => (
              <Apartado key={ruta} to={`${base}/alertas/${ruta}`} label={titulo} />
            ))}
          </EnlaceMenu>
          <Apartado to={`${base}/cargue`} label="Cargue de listas" leftSection={<IconUpload size={18} />}
            rightSection={<Badge size="xs" color="gray" variant="light">pronto</Badge>} />
          <Apartado to={`${base}/datos`} label="Datos de la operación" leftSection={<IconSettings size={18} />} />
        </Card>
        <Stack gap="md" flex={1} miw={0}>
          <Outlet context={contexto} />
        </Stack>
      </Group>
    </Stack>
  );
}
