import { Text } from '@mantine/core';
import { Seccion } from '../../componentes/Pagina';

/** Cargue de listas: en pausa (stand-by). Se deja el lugar en el menú. */
export function Cargue() {
  return (
    <Seccion titulo="Cargue de listas" descripcion="Este apartado está en pausa: se construirá después de los exportes y las alertas.">
      <Text size="sm">Wolkvox acepta máximo 10.000 registros por cargue.</Text>
    </Seccion>
  );
}
