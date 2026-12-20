import { useState } from 'react';
import { Button, Group, List, Spoiler, Stack, Table, Text, TextInput } from '@mantine/core';
import { IconDownload, IconPlayerPlay } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import { api, textoError, urlDescarga } from '../../../api/cliente';
import type { ResultadoReporte as Resultado, ResumenDia } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { CajaError, Cargando, InsigniaEstado } from '../../../componentes/Mensajes';
import { Datos, Seccion } from '../../../componentes/Pagina';
import { Tabla } from '../../../componentes/Tabla';
import { fechaHora } from '../../../lib/formato';
import { useOperacion, useRecargarOperacion } from '../contexto';
import { ResultadoReporte } from './ResultadoReporte';

/** Reportes de alertas: generar uno manual, el acumulado del día por skill y el historial. */
export function Reportes() {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const [resultado, setResultado] = useState<Resultado | null>(null);
  const [generando, setGenerando] = useState(false);

  const generar = async () => {
    setGenerando(true);
    try {
      setResultado(await api.post<Resultado>(`/operaciones/${op.id}/reportes`));
      await recargar(op.id);
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setGenerando(false);
    }
  };

  return (
    <>
      <Seccion titulo="Reporte manual"
        descripcion="Consulta Wolkvox ahora, genera el Excel y envía la alerta. No cambia la hora de los reportes automáticos.">
        <Group><Button leftSection={<IconPlayerPlay size={16} />} loading={generando} onClick={generar}>Generar reporte ahora</Button></Group>
        {generando && <Text size="sm" c="dimmed">Generando… (consulta a Wolkvox)</Text>}
      </Seccion>
      {resultado && <ResultadoReporte r={resultado} />}
      <AcumuladoDia />
      <Historial />
    </>
  );
}

function AcumuladoDia() {
  const op = useOperacion();
  const [fecha, setFecha] = useState('');
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'reportes', 'dia', fecha],
    queryFn: () => api.get<ResumenDia>(`/operaciones/${op.id}/reportes/dia${fecha ? '?fecha=' + fecha : ''}`),
    refetchInterval: 30000,
  });
  const r = consulta.data;
  return (
    <Seccion titulo="Alertas del día (acumulado)"
      descripcion="Cada reporte suma sus alertas a las anteriores: aquí y en el Excel se ven todas las alertas del día."
      acciones={<TextInput type="date" aria-label="Día del acumulado" value={fecha || r?.fecha || ''} onChange={(e) => setFecha(e.currentTarget.value)} />}>
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {r && (!r.alertas
        ? <Text size="sm" c="dimmed">Ese día no hay alertas registradas.</Text>
        : (
          <Stack>
            <Datos filas={[['Alertas', <b key="a">{r.alertas}</b>], ['Agentes', String(r.agentes)], ['Cortes', String(r.cortes)]]} />
            <Tabla columnas={['Skill', 'Alertas', 'Agentes']} anchoMinimo={360}>
              {r.porSkill.map((s) => (
                <Table.Tr key={s.skill}>
                  <Table.Td fw={700}>{s.skill}</Table.Td>
                  <Table.Td className="numero">{s.alertas}</Table.Td>
                  <Table.Td className="numero">{s.agentes}</Table.Td>
                </Table.Tr>
              ))}
            </Tabla>
            <Group>
              <Button component="a" size="xs" variant="default" leftSection={<IconDownload size={14} />}
                href={urlDescarga(`/operaciones/${op.id}/reportes/dia/excel?fecha=${r.fecha}`)}>Excel con todas las alertas del día</Button>
            </Group>
          </Stack>
        ))}
    </Seccion>
  );
}

function Historial() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'reportes', 'historial'],
    queryFn: () => api.get<Resultado[]>(`/operaciones/${op.id}/reportes?limite=100`),
    refetchInterval: 30000,
  });
  return (
    <Seccion titulo="Historial">
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {consulta.data && (consulta.data.length === 0
        ? <Text size="sm" c="dimmed">Todavía no hay reportes de esta operación.</Text>
        : (
          <Tabla columnas={['Fecha', 'Tipo', 'Resultado', 'Agentes', 'Alertas', 'Enviado', 'Detalle', 'Excel']} anchoMinimo={900}>
            {consulta.data.map((r) => {
              const detalles = [...(r.motivoError ? [r.motivoError] : []), ...r.problemas, ...r.advertencias];
              return (
                <Table.Tr key={r.reporteId ?? r.inicio}>
                  <Table.Td>{fechaHora(r.inicio)}</Table.Td>
                  <Table.Td>
                    {r.origen === 'MANUAL' ? 'Manual' : 'Automático'}
                    {r.origen === 'MANUAL' && r.solicitadoPor && <Text size="xs" c="dimmed">{r.solicitadoPor}</Text>}
                  </Table.Td>
                  <Table.Td><InsigniaEstado estado={r.estado} /></Table.Td>
                  <Table.Td className="numero">{r.agentes}</Table.Td>
                  <Table.Td className="numero">{r.alertas}</Table.Td>
                  <Table.Td>{r.notificaciones.length ? r.notificaciones.join(', ') : '—'}</Table.Td>
                  <Table.Td maw={320}>
                    {detalles.length
                      ? (
                        <Spoiler maxHeight={0} showLabel={`${detalles.length} mensaje(s)`} hideLabel="Ocultar">
                          <List size="xs">{detalles.map((d, i) => <List.Item key={i}>{d}</List.Item>)}</List>
                        </Spoiler>
                      )
                      : '—'}
                  </Table.Td>
                  <Table.Td>
                    {r.excelNombre && r.reporteId
                      ? <Button component="a" size="compact-xs" variant="subtle" href={urlDescarga(`/reportes/${r.reporteId}/excel`)}>Excel</Button>
                      : '—'}
                  </Table.Td>
                </Table.Tr>
              );
            })}
          </Tabla>
        ))}
    </Seccion>
  );
}
