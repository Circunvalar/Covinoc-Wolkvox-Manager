import { Anchor, Group, Stack, Text, ThemeIcon } from '@mantine/core';
import { IconCheck, IconCircleDashed } from '@tabler/icons-react';
import { Link, Outlet } from 'react-router';
import type { Operacion } from '../../../api/tipos';
import { Encabezado } from '../../../componentes/Pagina';
import { Pestanas } from '../../../componentes/Pestanas';
import { hora } from '../../../lib/formato';
import { useOperacion, type ContextoOperacion } from '../contexto';

/** Pasos para dejar lista la parte de alertas de una operación. */
export function pasosAlertas(op: Operacion): [string, boolean, string | null][] {
  return [
    ['Planta activa', op.agentesPlanta > 0 || op.plantaOrigen === 'BASE_DATOS', 'planta'],
    ['Skills seleccionadas', op.skillsSeleccionadas.length > 0, 'planta'],
    ['Reglas activas', op.reglasActivas > 0, 'reglas'],
    ['Enlace de Teams', !op.enviarTeams || op.tieneWebhook, 'envio'],
    ['Reportes automáticos activos', op.activa, 'envio'],
  ];
}

/** Apartado "Alertas": lo que falta configurar y cuatro pestañas que juntan las pantallas de alertas. */
export function MarcoAlertas() {
  const op = useOperacion();
  const pasos = pasosAlertas(op);
  const hechos = pasos.filter((p) => p[1]).length;
  const contexto: ContextoOperacion = { op };
  const base = `/operacion/${op.id}/alertas`;
  const descripcion = op.activa
    ? `Reporte a Teams cada ${op.periodicidadMinutos} minutos.${op.proximoReporte ? ` Próximo a las ${hora(op.proximoReporte)}.` : ''}`
    : 'Las alertas están apagadas. Se encienden en "Envío y tarjeta".';

  return (
    <Stack gap="lg">
      <Stack gap="md">
        <Encabezado titulo="Alertas" descripcion={descripcion} />
        {hechos < pasos.length && (
          <Group gap="lg" className="pasos-alertas" aria-label={`Para dejar listas las alertas: ${hechos} de ${pasos.length}`}>
            <Text size="sm" fw={600}>Para dejar listas las alertas ({hechos} de {pasos.length})</Text>
            {pasos.map(([texto, hecho, ruta]) => (
              <Group key={texto} gap={6} wrap="nowrap">
                <ThemeIcon size={18} radius="xl" color={hecho ? 'teal' : 'gray'} variant={hecho ? 'filled' : 'light'}>
                  {hecho ? <IconCheck size={12} /> : <IconCircleDashed size={12} />}
                </ThemeIcon>
                {hecho || !ruta
                  ? <Text size="sm" c={hecho ? 'dimmed' : undefined}>{texto}</Text>
                  : <Anchor component={Link} to={`${base}/${ruta}`} size="sm">{texto}</Anchor>}
              </Group>
            ))}
          </Group>
        )}
        <Pestanas etiqueta="Pantallas de alertas" pestanas={[
          [`${base}/envio`, 'Envío y tarjeta'],
          [`${base}/planta`, 'Planta y skills'],
          [`${base}/reglas`, 'Reglas y perfiles'],
          [`${base}/seguimiento`, 'Seguimiento del día'],
        ]} />
      </Stack>
      <Outlet context={contexto} />
    </Stack>
  );
}
