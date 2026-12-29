import { useEffect, useState } from 'react';
import { Badge, Button, Checkbox, Group, Stack, Table, Text, TextInput, Textarea, Tooltip } from '@mantine/core';
import { IconFileSpreadsheet, IconPlus, IconRefresh, IconRepeat, IconSettings } from '@tabler/icons-react';
import { Link } from 'react-router';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../api/cliente';
import type { CampanaActiva, DiaBitacora, FilaBitacora, ResultadoCierre, ResultadoRemarcar } from '../api/tipos';
import { aviso } from '../componentes/avisos';
import { confirmar } from '../componentes/confirmar';
import { CajaError, Cargando, Mensaje } from '../componentes/Mensajes';
import { Encabezado, Seccion } from '../componentes/Pagina';
import { Tabla } from '../componentes/Tabla';
import { fechaHora } from '../lib/formato';
import { InsigniaCargue } from './operacion/Cargue';

function hoyLocal(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

function porcentaje(f: FilaBitacora): string {
  return f.totalGestionado === null || f.registrosCargados === 0 ? '' : `${Math.round(f.totalGestionado * 100 / f.registrosCargados)}%`;
}

/** Bitácora (una para todas las operaciones): lo cargado hoy, remarcaciones, observaciones y cierre del día. */
export function Bitacora() {
  const cliente = useQueryClient();
  const [fecha, setFecha] = useState('');
  const clave = ['bitacora', fecha];
  const consulta = useQuery({
    queryKey: clave,
    queryFn: () => api.get<DiaBitacora>('/bitacora' + (fecha ? `?fecha=${fecha}` : '')),
    refetchInterval: (q) => (q.state.data?.filas.some((f) => f.estadoCargue === 'EN_COLA' || f.estadoCargue === 'CARGANDO') ? 5000 : 60000),
  });
  const [seleccion, setSeleccion] = useState<number[]>([]);
  const [ocupado, setOcupado] = useState<string | null>(null);
  const [resultados, setResultados] = useState<ResultadoCierre[] | null>(null);

  const dia = consulta.data;
  const esHoy = !fecha || fecha === hoyLocal();
  const recargar = () => cliente.invalidateQueries({ queryKey: ['bitacora'] });

  const cerrar = async (ids: number[], texto: string) => {
    if (!await confirmar('Cierre del día', `${texto} Se descarga el exporte de cada campaña (una consulta a Wolkvox por campaña) y se anota el total gestionado.`,
      { textoBoton: 'Hacer cierre' })) return;
    setOcupado('cierre');
    setResultados(null);
    try {
      const r = await api.post<ResultadoCierre[]>('/bitacora/cierre', { campanas: ids });
      setResultados(r);
      const errores = r.filter((x) => x.error).length;
      aviso(errores ? `Cierre con ${errores} error(es).` : 'Cierre hecho: exportes guardados.', errores ? 'error' : 'exito');
      setSeleccion([]);
      await recargar();
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setOcupado(null);
    }
  };

  const remarcar = async (c: CampanaActiva) => {
    if (!await confirmar('Remarcar', `Se vuelven a dejar para marcar los no contactados de ${c.campaignId} (NO-ANSWER, ANSWER-MACHINE, BUSY, ABANDON, FAILED, CONGESTION, UNKNOWN y NA), con la pausa entre cada uno. Tarda unos minutos.`,
      { textoBoton: 'Remarcar' })) return;
    setOcupado('remarcar-' + c.campanaId);
    try {
      const r = await api.post<ResultadoRemarcar>('/bitacora/remarcar', { campanaId: c.campanaId });
      aviso(`${r.remarcados} registro(s) vuelven a marcar${r.fallidos.length ? `; sin confirmar: ${r.fallidos.join(', ')}` : ''}.`, r.fallidos.length ? 'error' : 'exito');
      await recargar();
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setOcupado(null);
    }
  };

  const sumarRemarcacion = async (c: CampanaActiva) => {
    setOcupado('mas-' + c.campanaId);
    try {
      await api.post('/bitacora/remarcacion-manual', { campanaId: c.campanaId });
      await recargar();
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setOcupado(null);
    }
  };

  const emparejar = async () => {
    setOcupado('emparejar');
    try {
      const r = await api.post<{ aviso: string | null }>('/bitacora/emparejar');
      aviso(r.aviso ?? 'Bitácora consolidada actualizada.', r.aviso ? 'error' : 'exito');
      await recargar();
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setOcupado(null);
    }
  };

  const filaDe = (c: CampanaActiva) => dia?.filas.find((f) => f.campanaId === c.campanaId);
  const sinCarpetas = dia && (!dia.ajustes.carpetaSalida || !dia.ajustes.carpetaExportes);

  return (
    <Stack gap="lg">
      <Encabezado titulo="Bitácora"
        descripcion="Una sola bitácora para todas las operaciones. La app escribe Bitacora-app.xlsx en la carpeta de salida tras cada cambio y la consolidada con la manual cada 30 minutos."
        acciones={<>
          <TextInput type="date" aria-label="Fecha" value={fecha || dia?.fecha || ''} onChange={(e) => setFecha(e.currentTarget.value)} />
          <Button variant="default" component={Link} to="/configuracion" leftSection={<IconSettings size={16} />}>Ajustes</Button>
        </>} />
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {sinCarpetas && (
        <Mensaje tipo="aviso" titulo="Faltan carpetas">
          Configura la carpeta de salida (la sincronizada con OneDrive) y la de exportes en Configuración → Bitácora y cargue.
        </Mensaje>
      )}
      {dia && (
        <>
          <Seccion titulo="Archivos"
            acciones={<Button variant="default" leftSection={<IconRefresh size={16} />} loading={ocupado === 'emparejar'} onClick={emparejar}>Emparejar ahora</Button>}>
            <Group gap="lg">
              <Text size="sm"><IconFileSpreadsheet size={14} /> Última consolidada: {dia.estado.ultimoEmparejado ? fechaHora(dia.estado.ultimoEmparejado) : 'aún no'}</Text>
              {dia.estado.pendienteEscribir && <Badge color="orange" variant="light">Pendiente de escribir (archivo abierto); se reintenta cada 2 min</Badge>}
            </Group>
            {dia.estado.ultimoError && <Text size="sm" c="red">{dia.estado.ultimoError}</Text>}
          </Seccion>

          <Seccion titulo={`Campañas activas ${esHoy ? 'hoy' : 'ese día'}`}
            descripcion="Las campañas con base cargada por la app y las marcadas como activas en Campañas. A las 5 p. m. (o a la hora final si es más tarde) se hace el cierre automático."
            acciones={esHoy && <>
              <Button variant="default" disabled={seleccion.length === 0} loading={ocupado === 'cierre'}
                onClick={() => cerrar(seleccion, `Cierre de ${seleccion.length} campaña(s) seleccionada(s).`)}>Cierre de seleccionadas</Button>
              <Button disabled={dia.activas.length === 0} loading={ocupado === 'cierre'}
                onClick={() => cerrar([], `Cierre de las ${dia.activas.length} campañas activas.`)}>Cierre de todas</Button>
            </>}>
            {dia.activas.length === 0
              ? <Text size="sm" c="dimmed">No hay campañas activas.</Text>
              : (
                <Tabla anchoMinimo={900} columnas={['', 'Operación', 'Campaña', 'Tipo', 'Remarcaciones', 'Descarga', '']}>
                  {dia.activas.map((c) => {
                    const f = filaDe(c);
                    return (
                      <Table.Tr key={c.campanaId}>
                        <Table.Td><Checkbox aria-label={`Elegir ${c.campaignId}`} checked={seleccion.includes(c.campanaId)}
                          onChange={(e) => setSeleccion((s) => e.currentTarget.checked ? [...s, c.campanaId] : s.filter((x) => x !== c.campanaId))} /></Table.Td>
                        <Table.Td>{c.operacion}</Table.Td>
                        <Table.Td fw={700}>{c.campaignId}<Text size="xs" c="dimmed">{c.nombre}</Text></Table.Td>
                        <Table.Td><Badge variant="light" color={c.tipo === 'preview' ? 'cobalto' : 'cyan'}>{c.tipo}</Badge></Table.Td>
                        <Table.Td className="numero">{f?.remarcaciones ?? '—'}</Table.Td>
                        <Table.Td>{f?.descargaInforme || '—'}</Table.Td>
                        <Table.Td>
                          {esHoy && (
                            <Group gap={4} justify="flex-end" wrap="nowrap">
                              {c.conBase && (c.tipo === 'preview'
                                ? <Tooltip label="Remarcaste en Wolkvox: súmala aquí"><Button size="compact-xs" variant="light" leftSection={<IconPlus size={14} />}
                                  loading={ocupado === 'mas-' + c.campanaId} onClick={() => sumarRemarcacion(c)}>1 remarcación</Button></Tooltip>
                                : <Button size="compact-xs" variant="light" leftSection={<IconRepeat size={14} />}
                                  loading={ocupado === 'remarcar-' + c.campanaId} disabled={ocupado !== null && ocupado.startsWith('remarcar')}
                                  onClick={() => remarcar(c)}>Remarcar</Button>)}
                              <Button size="compact-xs" variant="default" loading={ocupado === 'cierre'}
                                onClick={() => cerrar([c.campanaId], `Cierre de ${c.campaignId}.`)}>Cierre</Button>
                            </Group>
                          )}
                        </Table.Td>
                      </Table.Tr>
                    );
                  })}
                </Tabla>
              )}
            {resultados && (
              <Mensaje tipo={resultados.some((r) => r.error) ? 'aviso' : 'exito'} titulo="Resultado del cierre"
                lista={resultados.map((r) => `${r.campaignId}: ${r.error ?? `${r.gestionados ?? '—'} gestionados · ${r.archivo}`}`)} />
            )}
          </Seccion>

          <Seccion titulo="Filas de la app" descripcion="Así quedan en Bitacora-app.xlsx. La observación se guarda al salir del cuadro.">
            {dia.filas.length === 0
              ? <Text size="sm" c="dimmed">La app no cargó bases ese día.</Text>
              : (
                <Tabla anchoMinimo={1300} columnas={['Inicio', 'Final', 'ID', 'Lista', 'Campaña', 'Registros', 'Gestionado', 'Marcación', '% Gestión',
                  'Descarga', 'Troncal', 'Remarc.', 'Cargue', 'Observación']}>
                  {dia.filas.map((f) => (
                    <Table.Tr key={f.id}>
                      <Table.Td>{f.horaInicio}</Table.Td>
                      <Table.Td>{f.horaFinal}</Table.Td>
                      <Table.Td fw={700}>{f.campaignId}</Table.Td>
                      <Table.Td>{f.nombreLista}</Table.Td>
                      <Table.Td>{f.nombreCampana}</Table.Td>
                      <Table.Td className="numero">{f.registrosCargados.toLocaleString('es-CO')}</Table.Td>
                      <Table.Td className="numero">{f.totalGestionado?.toLocaleString('es-CO') ?? ''}</Table.Td>
                      <Table.Td>{f.estrategiaMarcacion}</Table.Td>
                      <Table.Td className="numero">{porcentaje(f)}</Table.Td>
                      <Table.Td>{f.descargaInforme}</Table.Td>
                      <Table.Td>{f.troncal}</Table.Td>
                      <Table.Td className="numero">{f.remarcaciones}</Table.Td>
                      <Table.Td miw={130}><InsigniaCargue fila={f} /></Table.Td>
                      <Table.Td miw={220}><Observacion fila={f} editable={!!esHoy} /></Table.Td>
                    </Table.Tr>
                  ))}
                </Tabla>
              )}
          </Seccion>
        </>
      )}
    </Stack>
  );
}

function Observacion({ fila, editable }: { fila: FilaBitacora; editable: boolean }) {
  const [texto, setTexto] = useState(fila.observacion);
  useEffect(() => { setTexto(fila.observacion); }, [fila.observacion]);
  const guardar = async () => {
    if (texto === fila.observacion) return;
    try {
      await api.put('/bitacora/observacion', { campanaId: fila.campanaId, texto });
      aviso('Observación guardada.', 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
    }
  };
  if (!editable) return <Text size="sm">{fila.observacion}</Text>;
  return <Textarea size="xs" autosize minRows={1} maxRows={4} maxLength={1000} aria-label={`Observación ${fila.campaignId}`}
    value={texto} onChange={(e) => setTexto(e.currentTarget.value)} onBlur={guardar} />;
}
