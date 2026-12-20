import { Button, Group, List, Stack, Text } from '@mantine/core';
import { IconDownload } from '@tabler/icons-react';
import { urlDescarga } from '../../../api/cliente';
import type { ResultadoReporte as Resultado } from '../../../api/tipos';
import { InsigniaEstado, Mensaje, tipoDeEstado } from '../../../componentes/Mensajes';
import { fechaHora } from '../../../lib/formato';

/** Resultado de un reporte de alertas (manual o automático). */
export function ResultadoReporte({ r }: { r: Resultado }) {
  const fallo = r.estado === 'ERROR' || r.estado === 'OMITIDO';
  return (
    <Mensaje
      tipo={tipoDeEstado(r.estado)}
      titulo={<Group gap="xs">{r.operacion} · reporte {r.origen === 'MANUAL' ? 'manual' : 'automático'} <InsigniaEstado estado={r.estado} /></Group>}
    >
      <Stack gap={6}>
        <Text size="sm" c="dimmed">{fechaHora(r.inicio)} · {(r.duracionMs / 1000).toFixed(1)} s</Text>
        {fallo
          ? <Text size="sm">{r.motivoError}</Text>
          : (
            <Text size="sm">
              Agentes consultados: {r.agentes} · Alertas: {r.alertas}
              {r.alertas === 0 ? ' · Ningún agente excede los tiempos.' : ''}
              {r.notificaciones.length ? ` · Enviado por: ${r.notificaciones.join(', ')}` : ''}
            </Text>
          )}
        {r.problemas.length > 0 && (
          <div><Text size="sm" fw={700}>Fallas:</Text><List size="sm">{r.problemas.map((p, i) => <List.Item key={i}>{p}</List.Item>)}</List></div>
        )}
        {r.advertencias.length > 0 && (
          <div><Text size="sm" fw={700}>Avisos:</Text><List size="sm">{r.advertencias.map((p, i) => <List.Item key={i}>{p}</List.Item>)}</List></div>
        )}
        {r.reporteId && r.excelNombre && (
          <Group><Button component="a" href={urlDescarga(`/reportes/${r.reporteId}/excel`)} size="xs" variant="default"
            leftSection={<IconDownload size={14} />}>Excel del día</Button></Group>
        )}
      </Stack>
    </Mensaje>
  );
}
