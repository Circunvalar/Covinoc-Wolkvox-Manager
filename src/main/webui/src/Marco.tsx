import { Suspense } from 'react';
import { ActionIcon, Avatar, Badge, Box, Button, Container, Group, Indicator, Menu, Text, Tooltip, UnstyledButton, useComputedColorScheme, useMantineColorScheme } from '@mantine/core';
import { IconBell, IconChevronDown, IconKey, IconLogout, IconMoon, IconPlus, IconSun, IconUsers } from '@tabler/icons-react';
import { Link, Outlet, useLocation } from 'react-router';
import { useQuery } from '@tanstack/react-query';
import { api } from './api/cliente';
import type { Desconexion } from './api/tipos';
import { Cargando, CajaError } from './componentes/Mensajes';
import { hora } from './lib/formato';
import { CambiarClave } from './paginas/CambiarClave';
import { cerrarSesion, useSesion } from './sesion';

/** Barra superior y contenido. Si la persona entró con clave temporal, primero debe cambiarla. */
export function Marco() {
  const sesion = useSesion();
  const ubicacion = useLocation();
  const enConfiguracion = ubicacion.pathname.startsWith('/configuracion');
  const enBitacora = ubicacion.pathname.startsWith('/bitacora');
  const enOtra = ['/usuarios', '/clave'].some((r) => ubicacion.pathname.startsWith(r)) || enBitacora;

  let contenido = <Outlet />;
  if (sesion.isPending) contenido = <Cargando />;
  else if (sesion.data?.debeCambiarClave) contenido = <CambiarClave obligatorio />;

  // Sin AppShell de Mantine: mete sus medidas con una etiqueta <style>, que la política de seguridad no permite
  return (
    <>
      <Box component="header" className="barra">
        <Container size="xl" h="100%">
          <Group h="100%" justify="space-between" wrap="nowrap" gap="md">
            <Group h="100%" gap="md" wrap="nowrap">
              <Link to="/" className="barra-marca">
                <img src="/img/icono.svg" alt="" width={28} height={28} />
                <span className="solo-ancho">Covinoc Wolkvox <small>Manager</small></span>
              </Link>
              <nav className="pestanas" aria-label="Secciones">
                <Link to="/" className="pestana" aria-current={!enConfiguracion && !enOtra ? 'page' : undefined}>Operaciones</Link>
                <Link to="/bitacora" className="pestana" aria-current={enBitacora ? 'page' : undefined}>Bitácora</Link>
                <Link to="/configuracion" className="pestana" aria-current={enConfiguracion ? 'page' : undefined}>Configuración</Link>
              </nav>
            </Group>
            <Group gap={6} wrap="nowrap">
              <Button component={Link} to="/nueva" size="sm" radius="xl" className="solo-ancho" leftSection={<IconPlus size={16} />}>Nueva operación</Button>
              <ActionIcon component={Link} to="/nueva" size="lg" radius="xl" className="solo-movil" aria-label="Nueva operación"><IconPlus size={18} /></ActionIcon>
              <Notificaciones />
              <BotonTema />
              <MenuSesion />
            </Group>
          </Group>
        </Container>
      </Box>
      <Container component="main" size="xl" py="lg">
        {sesion.isError && <CajaError error={sesion.error} />}
        <Suspense fallback={<Cargando />}>{contenido}</Suspense>
      </Container>
    </>
  );
}

/** Campana con los avisos de desconexión pendientes de hoy en todas las operaciones. */
function Notificaciones() {
  const consulta = useQuery({
    queryKey: ['desconexiones-pendientes'],
    queryFn: () => api.get<Desconexion[]>('/desconexiones/pendientes'),
    refetchInterval: 60_000,
  });
  const lista = consulta.data ?? [];
  const porOperacion = new Map<number, Desconexion[]>();
  lista.forEach((d) => porOperacion.set(d.operacionId, [...(porOperacion.get(d.operacionId) ?? []), d]));

  return (
    <Menu position="bottom-end" width={320}>
      <Menu.Target>
        <Indicator disabled={lista.length === 0} color="red" size={16} label={lista.length > 99 ? '99+' : lista.length} offset={4}>
          <ActionIcon variant="subtle" color="gray" size="lg"
            aria-label={lista.length ? `${lista.length} desconexión(es) en revisión` : 'Avisos de desconexión'}>
            <IconBell size={18} />
          </ActionIcon>
        </Indicator>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Label>Desconexiones en revisión</Menu.Label>
        {consulta.isError && <Menu.Item disabled>No se pudieron consultar los avisos.</Menu.Item>}
        {!consulta.isError && lista.length === 0 && <Menu.Item disabled>No hay avisos pendientes.</Menu.Item>}
        {[...porOperacion.values()].map((grupo) => (
          <Menu.Item key={grupo[0].operacionId} component={Link} to={`/operacion/${grupo[0].operacionId}/alertas/desconexiones`}
            leftSection={<Badge color="red" variant="light" size="sm">{grupo.length}</Badge>}>
            <Text size="sm" fw={550} truncate>{grupo[0].operacion}</Text>
            <Text size="xs" c="dimmed" truncate>
              {grupo.slice(0, 3).map((d) => `${d.agenteNombre ?? d.agenteId} (${hora(d.desde)})`).join(', ')}
              {grupo.length > 3 ? ` y ${grupo.length - 3} más` : ''}
            </Text>
          </Menu.Item>
        ))}
      </Menu.Dropdown>
    </Menu>
  );
}

function BotonTema() {
  const { setColorScheme } = useMantineColorScheme({ keepTransitions: true });
  const oscuro = useComputedColorScheme('light') === 'dark';
  return (
    <Tooltip label={oscuro ? 'Modo claro' : 'Modo oscuro'}>
      <ActionIcon variant="subtle" color="gray" size="lg" aria-label="Cambiar modo claro u oscuro"
        onClick={() => setColorScheme(oscuro ? 'light' : 'dark')}>
        {oscuro ? <IconSun size={18} /> : <IconMoon size={18} />}
      </ActionIcon>
    </Tooltip>
  );
}

function MenuSesion() {
  const { data: s } = useSesion();
  if (!s) return null;
  const puedeSalir = s.loginLocal && Boolean(s.usuario);
  return (
    <Menu position="bottom-end" width={220}>
      <Menu.Target>
        <UnstyledButton aria-label="Opciones de la sesión">
          <Group gap={8} wrap="nowrap">
            <Avatar size={30} radius="xl" color="cobalto" variant="light">{(s.nombre || "?").slice(0, 1).toUpperCase()}</Avatar>
            <Text size="sm" fw={550} maw={160} className="solo-ancho" truncate title={s.usuario ?? ''}>{s.nombre}</Text>
            <IconChevronDown size={14} className="solo-ancho" />
          </Group>
        </UnstyledButton>
      </Menu.Target>
      <Menu.Dropdown>
        <Menu.Label>{s.maestro ? 'Usuario maestro (.env)' : s.esAdmin ? 'Administrador' : 'Analista'}</Menu.Label>
        {s.loginLocal && s.esAdmin && (
          <Menu.Item component={Link} to="/usuarios" leftSection={<IconUsers size={16} />}>Usuarios</Menu.Item>
        )}
        {puedeSalir && !s.maestro && (
          <Menu.Item component={Link} to="/clave" leftSection={<IconKey size={16} />}>Cambiar mi clave</Menu.Item>
        )}
        {puedeSalir && (
          <Menu.Item color="red" leftSection={<IconLogout size={16} />} onClick={cerrarSesion}>Cerrar sesión</Menu.Item>
        )}
        {!puedeSalir && <Menu.Item disabled>Sin inicio de sesión (modo local)</Menu.Item>}
      </Menu.Dropdown>
    </Menu>
  );
}
