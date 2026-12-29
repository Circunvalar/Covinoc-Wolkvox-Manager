import { useState } from 'react';
import { Box, Button, Group, Modal, Stack, Text, TextInput, UnstyledButton } from '@mantine/core';
import { IconArrowUp, IconFile, IconFolder, IconFolderOpen } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import { api } from '../api/cliente';
import type { ListadoCarpetas } from '../api/tipos';
import { CajaError, Cargando } from './Mensajes';

/**
 * Campo de ruta con un explorador de las carpetas de este computador (el servidor solo lista
 * nombres; no lee archivos). Con {@code archivo} se elige un .xlsx en vez de una carpeta.
 */
export function CampoRuta({ etiqueta, descripcion, valor, onCambio, archivo = false }: {
  etiqueta: string; descripcion?: string; valor: string; onCambio: (ruta: string) => void; archivo?: boolean;
}) {
  const [abierto, setAbierto] = useState(false);
  return (
    <>
      <Group align="flex-end" gap="xs" wrap="nowrap">
        <TextInput label={etiqueta} description={descripcion} value={valor} flex={1}
          placeholder={archivo ? 'C:\\...\\Bitacora.xlsx' : 'C:\\...\\Carpeta'} onChange={(e) => onCambio(e.currentTarget.value)} />
        <Button variant="default" leftSection={<IconFolderOpen size={16} />} onClick={() => setAbierto(true)}>Examinar</Button>
      </Group>
      {abierto && (
        <ExploradorCarpetas inicial={valor} archivo={archivo} onCerrar={() => setAbierto(false)}
          onElegir={(r) => { onCambio(r); setAbierto(false); }} />
      )}
    </>
  );
}

function carpetaDe(ruta: string, archivo: boolean): string {
  if (!archivo || !ruta) return ruta;
  const i = Math.max(ruta.lastIndexOf('/'), ruta.lastIndexOf('\\'));
  return i > 0 ? ruta.slice(0, i) : '';
}

export function ExploradorCarpetas({ inicial, archivo, onElegir, onCerrar }: {
  inicial: string; archivo: boolean; onElegir: (ruta: string) => void; onCerrar: () => void;
}) {
  const [ruta, setRuta] = useState(carpetaDe(inicial, archivo));
  const consulta = useQuery({
    queryKey: ['carpetas', ruta],
    queryFn: () => api.get<ListadoCarpetas>('/carpetas' + (ruta ? `?ruta=${encodeURIComponent(ruta)}` : '')),
    retry: false,
  });
  const datos = consulta.data;
  const archivos = (datos?.archivos ?? []).filter((a) => a.nombre.toLowerCase().endsWith('.xlsx'));
  return (
    // lockScroll: el bloqueo de desplazamiento mete una etiqueta <style> que la CSP no permite
    <Modal opened lockScroll={false} onClose={onCerrar} size="lg" title={archivo ? 'Elegir archivo de Excel' : 'Elegir carpeta'}>
      <Stack gap="sm">
        <Group gap="xs" wrap="nowrap">
          <Button size="xs" variant="default" leftSection={<IconArrowUp size={14} />} disabled={!datos || datos.padre === null}
            onClick={() => setRuta(datos?.padre ?? '')}>Subir</Button>
          <Text size="sm" fw={600} truncate="start">{datos?.ruta || 'Este computador'}</Text>
        </Group>
        {consulta.isPending && <Cargando />}
        {consulta.isError && (
          <>
            <CajaError error={consulta.error} />
            <Button size="xs" variant="subtle" onClick={() => setRuta('')}>Volver al inicio</Button>
          </>
        )}
        {datos && (
          <Box className="lista-explorador">
            <Stack gap={2}>
              {datos.carpetas.map((c) => (
                <UnstyledButton key={c.ruta} className="fila-explorador" onClick={() => setRuta(c.ruta)}>
                  <Group gap="xs" wrap="nowrap"><IconFolder size={16} /><Text size="sm">{c.nombre}</Text></Group>
                </UnstyledButton>
              ))}
              {archivo && archivos.map((a) => (
                <UnstyledButton key={a.ruta} className="fila-explorador" onClick={() => onElegir(a.ruta)}>
                  <Group gap="xs" wrap="nowrap"><IconFile size={16} /><Text size="sm" fw={600}>{a.nombre}</Text></Group>
                </UnstyledButton>
              ))}
              {datos.carpetas.length === 0 && (!archivo || archivos.length === 0) && (
                <Text size="sm" c="dimmed">No hay carpetas{archivo ? ' ni archivos .xlsx' : ''} aquí.</Text>
              )}
            </Stack>
          </Box>
        )}
        {!archivo && (
          <Group justify="flex-end">
            <Button variant="default" onClick={onCerrar}>Cancelar</Button>
            <Button disabled={!datos?.ruta} onClick={() => datos && onElegir(datos.ruta)}>Usar esta carpeta</Button>
          </Group>
        )}
      </Stack>
    </Modal>
  );
}
