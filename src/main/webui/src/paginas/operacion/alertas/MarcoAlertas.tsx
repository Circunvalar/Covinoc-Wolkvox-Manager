import { Anchor, Card, Group, Progress, Stack, Text, ThemeIcon } from '@mantine/core';
import { IconCheck, IconCircleDashed } from '@tabler/icons-react';
import { Link, Outlet } from 'react-router';
import type { Operacion } from '../../../api/tipos';
import { useOperacion, type ContextoOperacion } from '../contexto';

/** Pasos para dejar lista la parte de alertas de una operación. */
export function pasosAlertas(op: Operacion): [string, boolean, string | null][] {
  return [
    ['Planta activa', op.agentesPlanta > 0 || op.plantaOrigen === 'BASE_DATOS', 'planta'],
    ['Skills seleccionadas', op.skillsSeleccionadas.length > 0, 'skills'],
    ['Reglas activas', op.reglasActivas > 0, 'reglas'],
    ['Enlace de Teams', !op.enviarTeams || op.tieneWebhook, 'envio'],
    ['Reportes automáticos activos', op.activa, 'envio'],
  ];
}

/** Marco del apartado "Alertas a Teams": muestra lo que falta configurar y la pantalla elegida. */
export function MarcoAlertas() {
  const op = useOperacion();
  const pasos = pasosAlertas(op);
  const hechos = pasos.filter((p) => p[1]).length;
  const contexto: ContextoOperacion = { op };

  return (
    <Stack gap="md">
      {hechos < pasos.length && (
        <Card withBorder padding="md" radius="md">
          <Stack gap="xs">
            <Group justify="space-between">
              <Text fw={700}>Para dejar listas las alertas</Text>
              <Text size="sm" c="dimmed">{hechos} de {pasos.length}</Text>
            </Group>
            <Progress value={(hechos / pasos.length) * 100} size="sm" aria-label="Pasos de las alertas" />
            <Group gap="lg">
              {pasos.map(([texto, hecho, ruta]) => (
                <Group key={texto} gap={6} wrap="nowrap">
                  <ThemeIcon size={20} radius="xl" color={hecho ? 'teal' : 'gray'} variant={hecho ? 'filled' : 'light'}>
                    {hecho ? <IconCheck size={13} /> : <IconCircleDashed size={13} />}
                  </ThemeIcon>
                  {hecho || !ruta
                    ? <Text size="sm" c={hecho ? 'dimmed' : undefined}>{texto}</Text>
                    : <Anchor component={Link} to={`/operacion/${op.id}/alertas/${ruta}`} size="sm">{texto}</Anchor>}
                </Group>
              ))}
            </Group>
          </Stack>
        </Card>
      )}
      <Outlet context={contexto} />
    </Stack>
  );
}
