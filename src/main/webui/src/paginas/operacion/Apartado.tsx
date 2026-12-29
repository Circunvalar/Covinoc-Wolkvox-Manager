import type { ReactNode } from 'react';
import { Stack } from '@mantine/core';
import { Outlet } from 'react-router';
import { Encabezado } from '../../componentes/Pagina';
import { Pestanas } from '../../componentes/Pestanas';
import { useOperacion, type ContextoOperacion } from './contexto';

/**
 * Uno de los cinco apartados del menú lateral: título, descripción y, si tiene varias pantallas,
 * pestañas. `pestanas` recibe la dirección base de la operación (/operacion/{id}).
 */
export function Apartado({ titulo, descripcion, acciones, pestanas }: {
  titulo: string;
  descripcion?: ReactNode;
  acciones?: ReactNode;
  pestanas?: (base: string) => [string, string, boolean?][];
}) {
  const op = useOperacion();
  const contexto: ContextoOperacion = { op };
  return (
    <Stack gap="lg">
      <Stack gap="md">
        <Encabezado titulo={titulo} descripcion={descripcion} acciones={acciones} />
        {pestanas && <Pestanas etiqueta={`Pantallas de ${titulo}`} pestanas={pestanas(`/operacion/${op.id}`)} />}
      </Stack>
      <Outlet context={contexto} />
    </Stack>
  );
}
