import { Suspense } from 'react';
import { ActionIcon, Avatar, Box, Button, Container, Group, Indicator, Menu, Text, Tooltip, UnstyledButton, useComputedColorScheme, useMantineColorScheme } from '@mantine/core';
import { IconBell, IconChevronDown, IconKey, IconLogout, IconMoon, IconPlus, IconSun, IconUsers } from '@tabler/icons-react';
import { Link, Outlet, useLocation } from 'react-router';
import { Cargando, CajaError } from './componentes/Mensajes';
import { CambiarClave } from './paginas/CambiarClave';
import { cerrarSesion, useSesion } from './sesion';

/** Barra superior y contenido. Si la persona entró con clave temporal, primero debe cambiarla. */
export function Marco() {
  const sesion = useSesion();
  const ubicacion = useLocation();
  const enConfiguracion = ubicacion.pathname.startsWith('/configuracion');
  const enOtra = ['/usuarios', '/clave'].some((r) => ubicacion.pathname.startsWith(r));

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

/** Lugar reservado para los avisos de desconexiones (por construir). */
function Notificaciones() {
  return (
    <Tooltip label="Aquí llegarán los avisos de desconexiones para revisar (próximamente)" multiline w={240}>
      <Indicator disabled color="red" size={8} className="solo-ancho">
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
