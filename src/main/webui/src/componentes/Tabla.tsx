import type { ReactNode } from 'react';
import { Box, Table } from '@mantine/core';

/** Tabla con encabezado, rayas y desplazamiento horizontal si no cabe. */
export function Tabla({ columnas, children, anchoMinimo = 640 }: {
  columnas: ReactNode[]; children: ReactNode; anchoMinimo?: number;
}) {
  return (
    <Box className="tabla-marco">
    <Table.ScrollContainer minWidth={anchoMinimo}>
      <Table highlightOnHover verticalSpacing="xs" fz="sm">
        <Table.Thead>
          <Table.Tr>{columnas.map((c, i) => <Table.Th key={i}>{c}</Table.Th>)}</Table.Tr>
        </Table.Thead>
        <Table.Tbody>{children}</Table.Tbody>
      </Table>
    </Table.ScrollContainer>
    </Box>
  );
}
