import { Anchor, Badge, Card, Group, NavLink as EnlaceMenu, Stack, Title } from '@mantine/core';
import { IconArrowLeft, IconBell, IconChartBar, IconDownload, IconListDetails, IconSettings, IconUpload } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import type { ReactNode } from 'react';
import { Link, Outlet, useLocation, useParams } from 'react-router';
import { api } from '../../api/cliente';
import type { Operacion } from '../../api/tipos';
import { CajaError, Cargando, InsigniaActiva } from '../../componentes/Mensajes';
import { claseDivision } from '../Panel';
import type { ContextoOperacion } from './contexto';

/** Enlace del menú lateral, marcado cuando es la pantalla abierta. */
function Apartado({ to, label, leftSection, rightSection, exacto = false }: {
  to: string; label: string; leftSection?: ReactNode; rightSection?: ReactNode; exacto?: boolean;
}) {
  const { pathname } = useLocation();
  const activo = pathname === to || (!exacto && pathname.startsWith(to + '/'));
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
  ['excepciones', 'Excepciones del día'],
  ['desconexiones', 'Desconexiones'],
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
    <Stack gap="md" className={claseDivision(op.division)}>
      <Anchor component={Link} to="/" size="sm"><Group gap={4}><IconArrowLeft size={14} />Operaciones</Group></Anchor>
      <Stack gap={8}>
        <Group gap="sm" align="center">
          <Title order={1}>{op.nombre}</Title>
          <InsigniaActiva activa={op.activa} />
        </Group>
        <div className="operacion-meta">
          <span className="titulo-division">{op.division ?? 'Sin división'}</span>
          <span>Servidor <b>{op.servidorWolkvox}</b></span>
          <span>Token <b>{op.tokenOculto}</b></span>
          {op.vehiculo && <span>Vehículo <b>{op.vehiculo}</b></span>}
        </div>
      </Stack>

      <Group align="flex-start" gap="lg" wrap="nowrap" className="diseno-operacion">
        <Card withBorder padding="xs" w={250} miw={250} radius="lg" className="pegajoso menu-operacion" component="nav" aria-label="Apartados de la operación">
          <Apartado to={`${base}/campanas`} label="Campañas"
            leftSection={<IconListDetails size={18} />} rightSection={<Badge size="sm" variant="light">{total}</Badge>} />
          <Apartado to={`${base}/exportes`} label="Exportes"
            leftSection={<IconDownload size={18} />}
            rightSection={total ? <Badge size="sm" variant="light" color={exportadasHoy === total ? 'teal' : 'yellow'}>{exportadasHoy}/{total}</Badge> : null} />
          <EnlaceMenu label="Avance preview" leftSection={<IconChartBar size={18} />} defaultOpened childrenOffset={28}>
            <Apartado to={`${base}/avance`} label="Campañas y envío" exacto />
            <Apartado to={`${base}/avance/mensaje`} label="Mensaje de Teams" />
          </EnlaceMenu>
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
