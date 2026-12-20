import { Button, Stack, Text, Title } from '@mantine/core';
import { Link } from 'react-router';

export function NoEncontrada() {
  return (
    <Stack align="center" py="xl" gap="sm">
      <Title order={2}>Página no encontrada</Title>
      <Text c="dimmed">La dirección no corresponde a ninguna pantalla.</Text>
      <Button component={Link} to="/" variant="light">Volver a las operaciones</Button>
    </Stack>
  );
}
