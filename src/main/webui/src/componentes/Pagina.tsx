import { Fragment, type ReactNode } from 'react';
import { Box, Group, Stack, Text, Title } from '@mantine/core';

/** Título de la pantalla con descripción y botones a la derecha. */
export function Encabezado({ titulo, descripcion, acciones, nivel = 1 }: {
  titulo: ReactNode; descripcion?: ReactNode; acciones?: ReactNode; nivel?: 1 | 2 | 3;
}) {
  return (
    <Group justify="space-between" align="flex-start" wrap="wrap" gap="md">
      <Stack gap={4} maw={760}>
        <Title order={nivel}>{titulo}</Title>
        {descripcion && <Text c="dimmed" size="sm">{descripcion}</Text>}
      </Stack>
      {acciones && <Group gap="xs">{acciones}</Group>}
    </Group>
  );
}

/** Una sección de la pantalla: título, descripción y una línea fina que la separa de la siguiente. */
export function Seccion({ titulo, descripcion, acciones, children }: {
  titulo?: ReactNode; descripcion?: ReactNode; acciones?: ReactNode; children?: ReactNode;
}) {
  return (
    <Box component="section" className="seccion">
      <Stack gap="md">
        {(titulo || acciones) && (
          <Group justify="space-between" align="flex-start" wrap="wrap" gap="sm">
            <Stack gap={2} maw={760}>
              {titulo && <Title order={3}>{titulo}</Title>}
              {descripcion && <Text c="dimmed" size="sm">{descripcion}</Text>}
            </Stack>
            {acciones && <Group gap="xs">{acciones}</Group>}
          </Group>
        )}
        {!titulo && !acciones && descripcion && <Text c="dimmed" size="sm">{descripcion}</Text>}
        {children}
      </Stack>
    </Box>
  );
}

/** Lista "etiqueta: valor" en dos columnas. */
export function Datos({ filas }: { filas: [string, ReactNode][] }) {
  return (
    <dl className="datos">
      {filas.map(([etiqueta, valor]) => (
        <Fragment key={etiqueta}>
          <dt>{etiqueta}</dt>
          <dd>{valor}</dd>
        </Fragment>
      ))}
    </dl>
  );
}
