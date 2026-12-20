import { Suspense } from 'react';
import { ActionIcon, Box, Button, Container, Group, Indicator, Menu, Text, Tooltip, UnstyledButton, useComputedColorScheme, useMantineColorScheme } from '@mantine/core';
import { IconBell, IconChevronDown, IconKey, IconLogout, IconMoon, IconPlus, IconSettings, IconSun, IconUsers } from '@tabler/icons-react';
import { Link, NavLink, Outlet, useLocation } from 'react-router';
import { Cargando, CajaError } from './componentes/Mensajes';
import { CambiarClave } from './paginas/CambiarClave';
import { cerrarSesion, useSesion } from './sesion';

/** Barra superior y contenido. Si la persona entró con clave temporal, primero debe cambiarla. */
export function Marco() {
  const sesion = useSesion();
  const ubicacion = useLocation();
  const enConfiguracion = ubicacion.pathname.startsWith('/configuracion');

  let contenido = <Outlet />;
  if (sesion.isPending) contenido = <Cargando />;
  else if (sesion.data?.debeCambiarClave) contenido = <CambiarClave obligatorio />;

  // Sin AppShell de Mantine: mete sus medidas con una etiqueta <style>, que la política de seguridad no permite
  return (
    <>
      <Box component="header" className="barra">
        <Group h="100%" px="md" justify="space-between" wrap="nowrap">
          <Link to="/" className="barra-marca">
            <img src="/img/icono.svg" alt="" width={28} height={28} />
            <span>Covinoc Wolkvox Manager</span>
          </Link>
          <Group gap="xs" wrap="nowrap">
            <Button component={NavLink} to="/" variant={!enConfiguracion ? 'light' : 'subtle'} size="sm">Operaciones</Button>
            <Button component={NavLink} to="/configuracion" variant={enConfiguracion ? 'light' : 'subtle'} size="sm"
              leftSection={<IconSettings size={16} />}>Configuración</Button>
            <Button component={Link} to="/nueva" size="sm" leftSection={<IconPlus size={16} />}>Nueva operación</Button>
            <Notificaciones />
            <BotonTema />
            <MenuSesion />
          </Group>
        </Group>
      </Box>
      <Container component="main" size="xl" py="lg">
        {sesion.isError && <CajaError error={sesion.error} />}
        <Suspense fallback={<Cargando />}>{contenido}</Suspense>
      </Container>
    </>
  );
}

/** Lugar reservado para los avisos de desconexiones (por construir). */
function Notificaciones() {
  return (
    <Tooltip label="Aquí llegarán los avisos de desconexiones para revisar (próximamente)" multiline w={240}>
      <Indicator disabled color="red" size={8}>
        <ActionIcon variant="subtle" color="gray" size="lg" aria-label="Notificaciones (próximamente)">
          <IconBell size={18} />
        </ActionIcon>
      </Indicator>
    </Tooltip>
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
          <Group gap={4} wrap="nowrap">
            <Text size="sm" fw={600} maw={160} truncate title={s.usuario ?? ''}>{s.nombre}</Text>
            <IconChevronDown size={14} />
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
