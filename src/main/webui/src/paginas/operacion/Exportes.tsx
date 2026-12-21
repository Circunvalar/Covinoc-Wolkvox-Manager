import { useState } from 'react';
import { Anchor, Button, Code, Group, Progress, Stack, Table, Text } from '@mantine/core';
import { IconDownload, IconFileZip } from '@tabler/icons-react';
import { Link } from 'react-router';
import { api } from '../../api/cliente';
import type { Campana, Exporte } from '../../api/tipos';
import { aviso } from '../../componentes/avisos';
import { CajaError, Cargando, InsigniaExporte, Mensaje, type TipoMensaje } from '../../componentes/Mensajes';
import { Seccion } from '../../componentes/Pagina';
import { Tabla } from '../../componentes/Tabla';
import { exportadasHoy, leerResumen, lineaResumen } from '../../lib/exportes';
import { hora, numero } from '../../lib/formato';
import { useCampanas } from './consultasCampanas';
import { useOperacion, useRecargarOperacion } from './contexto';

interface Aviso {
  tipo: TipoMensaje;
  titulo: string;
  lista: string[];
}

/**
 * Exportes en Excel de las campañas de la operación, con el nombre estándar
 * <ID>-<tipo>-<nombre>-<ddMMaaaa>.xlsx. El archivo se descarga solo en este equipo.
 */
export function Exportes() {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const campanas = useCampanas(op.id);
  const [enCurso, setEnCurso] = useState<Set<number>>(new Set());
  const [todas, setTodas] = useState(false);
  const [resultado, setResultado] = useState<Aviso | null>(null);
  const [error, setError] = useState<unknown>(null);

  const exportarUna = async (c: Campana) => {
    if (enCurso.has(c.id)) return;
    setEnCurso((s) => new Set(s).add(c.id));
    setError(null);
    try {
      const r = await api.descargar(`/operaciones/${op.id}/campanas/${c.id}/exporte`);
      const registros = r.cabeceras.get('X-Exporte-Registros');
      const total = r.cabeceras.get('X-Exporte-Total');
      if (r.cabeceras.get('X-Exporte-Incompleto') === 'true') {
        setResultado({
          tipo: 'aviso',
          titulo: `El exporte de ${c.campaignId} puede estar incompleto`,
          lista: [
            `Wolkvox informó ${total || 'un total desconocido'} registros y llegaron ${registros}.`,
            'Wolkvox entrega máximo 60.000 registros por descarga. Revisa el archivo antes de entregarlo a Analítica.',
            `Archivo descargado: ${r.nombre}`,
          ],
        });
        aviso(`Exporte descargado con aviso: ${r.nombre}`, 'error');
      } else {
        setResultado(null);
        aviso(`Descargado: ${r.nombre} (${registros} registros)`, 'exito');
      }
    } catch (e) {
      setError(e);
    } finally {
      setEnCurso((s) => {
        const n = new Set(s);
        n.delete(c.id);
        return n;
      });
      await recargar(op.id);
    }
  };

  const exportarTodas = async () => {
    setTodas(true);
    setError(null);
    try {
      const r = await api.descargar(`/operaciones/${op.id}/exportes/todas`);
      const resumen = leerResumen(r.cabeceras.get('X-Exporte-Resumen'));
      const fallas = resumen.filter((x) => x.resultado === 'ERROR').length;
      const incompletos = resumen.filter((x) => x.resultado === 'INCOMPLETO').length;
      setResultado({
        tipo: fallas ? 'error' : incompletos ? 'aviso' : 'exito',
        titulo: `${r.nombre}: ${resumen.length - fallas} de ${resumen.length} campañas exportadas`,
        lista: resumen.map(lineaResumen),
      });
      aviso(`Descargado: ${r.nombre}`, 'exito');
    } catch (e) {
      setError(e);
    } finally {
      setTodas(false);
      await recargar(op.id);
    }
  };

  const lista = campanas.data ?? [];
  const hechas = exportadasHoy(lista);

  return (
    <Seccion
      titulo="Exportes de campañas"
      descripcion={<>El archivo llega en Excel con el nombre <Code>{'<ID campaña>-<tipo>-<nombre>-<ddMMaaaa>.xlsx'}</Code> y se descarga solo en este equipo.</>}
      acciones={lista.length > 0 && (
        <Button leftSection={<IconFileZip size={16} />} loading={todas} onClick={exportarTodas}>Exportar todas (.zip)</Button>
      )}
    >
      {todas && <Text size="sm" c="dimmed">Exportando todas, una por una (puede tardar por los límites de Wolkvox)…</Text>}
      {resultado && <Mensaje tipo={resultado.tipo} titulo={resultado.titulo} lista={resultado.lista} />}
      {error !== null && <CajaError error={error} />}
      {campanas.isPending && <Cargando />}
      {campanas.isError && <CajaError error={campanas.error} />}
      {campanas.data && lista.length === 0 && (
        <Text size="sm" c="dimmed">
          Aún no hay campañas en esta operación. <Anchor component={Link} to={`/operacion/${op.id}/campanas`}>Agrégalas en Campañas</Anchor>.
        </Text>
      )}
      {lista.length > 0 && (
        <Stack gap="sm">
          <div>
            <Group justify="space-between" mb={4}>
              <Text size="sm" fw={600}>
                {hechas === lista.length ? `Las ${lista.length} campañas ya se exportaron hoy.` : `${hechas} de ${lista.length} campañas exportadas hoy`}
              </Text>
              {hechas < lista.length && <Text size="sm" c="dimmed">{lista.length - hechas} pendiente(s)</Text>}
            </Group>
            <Progress value={(hechas / lista.length) * 100} color="var(--color-division)" size={6} radius="xl" aria-label="Campañas exportadas hoy" />
          </div>
          <Tabla columnas={['ID', 'Campaña', 'Tipo', 'Exporte de hoy', '']}>
            {lista.map((c) => (
              <Table.Tr key={c.id}>
                <Table.Td fw={700}>{c.campaignId}</Table.Td>
                <Table.Td>{c.nombre}</Table.Td>
                <Table.Td>{c.tipo}</Table.Td>
                <Table.Td><EstadoExporte e={c.exporteHoy} /></Table.Td>
                <Table.Td>
                  <Group justify="flex-end">
                    <Button size="xs" leftSection={<IconDownload size={14} />} loading={enCurso.has(c.id)} disabled={todas}
                      onClick={() => exportarUna(c)}>Exportar</Button>
                  </Group>
                </Table.Td>
              </Table.Tr>
            ))}
          </Tabla>
        </Stack>
      )}
    </Seccion>
  );
}

function EstadoExporte({ e }: { e: Exporte | null }) {
  return (
    <Stack gap={2}>
      <InsigniaExporte resultado={e?.resultado ?? null} />
      {e && (
        <Text size="xs" c="dimmed">
          {hora(e.fechaHora)} · {e.usuario}{e.registros !== null ? ` · ${numero(e.registros)} registros` : ''}
        </Text>
      )}
      {e?.mensaje && <Text size="xs" c="dimmed">{e.mensaje}</Text>}
    </Stack>
  );
}
