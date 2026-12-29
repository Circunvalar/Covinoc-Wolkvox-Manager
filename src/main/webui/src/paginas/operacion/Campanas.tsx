import { useState } from 'react';
import { Badge, Button, Group, Select, Stack, Switch, Table, Text, TextInput } from '@mantine/core';
import { IconPlus, IconSearch, IconTrash } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import { api, textoError } from '../../api/cliente';
import type { Campana, CampanaWolkvox } from '../../api/tipos';
import { aviso } from '../../componentes/avisos';
import { confirmar } from '../../componentes/confirmar';
import { CajaError, Cargando } from '../../componentes/Mensajes';
import { Seccion } from '../../componentes/Pagina';
import { Tabla } from '../../componentes/Tabla';
import { fechaHora } from '../../lib/formato';
import { useCampanas } from './consultasCampanas';
import { useOperacion, useRecargarOperacion } from './contexto';

/** Campañas registradas de la operación: agregar desde la lista de Wolkvox o por ID, y quitar. */
export function Campanas() {
  const op = useOperacion();
  const campanas = useCampanas(op.id);
  const recargar = useRecargarOperacion();

  const quitar = async (c: Campana) => {
    if (!await confirmar('Quitar campaña', `¿Quitar ${c.campaignId} · ${c.nombre} de esta operación? En Wolkvox no cambia nada.`,
      { textoBoton: 'Quitar', peligro: true })) return;
    try {
      await api.eliminar(`/operaciones/${op.id}/campanas/${c.id}`);
      aviso('Campaña quitada.', 'exito');
      await recargar(op.id);
    } catch (e) {
      aviso(textoError(e), 'error');
    }
  };

  const cambiar = async (c: Campana, ruta: string, cuerpo: object, texto: string) => {
    try {
      await api.put(`/operaciones/${op.id}/campanas/${c.id}/${ruta}`, cuerpo);
      aviso(texto, 'exito');
      await recargar(op.id);
    } catch (e) {
      aviso(textoError(e), 'error');
    }
  };

  return (
    <>
      <Seccion titulo="Campañas de la operación"
        descripcion="Las campañas de Wolkvox con las que trabaja esta operación. Desde aquí se exportan y, más adelante, se cargarán sus listas.">
        {campanas.isPending && <Cargando />}
        {campanas.isError && <CajaError error={campanas.error} />}
        {campanas.data && (campanas.data.length === 0
          ? <Text c="dimmed" size="sm">Aún no hay campañas en esta operación. Agrégalas abajo desde la lista de Wolkvox o escribiendo su ID.</Text>
          : (
            <Tabla anchoMinimo={860} columnas={['ID', 'Campaña', 'Tipo', 'Marcación', 'Activa hoy', 'Agregada', '']}>
              {campanas.data.map((c) => (
                <Table.Tr key={c.id}>
                  <Table.Td fw={700}>{c.campaignId}</Table.Td>
                  <Table.Td>{c.nombre}{c.skillId && <Text size="xs" c="dimmed">Skill {c.skillId}</Text>}</Table.Td>
                  <Table.Td><Badge variant="light" color={c.tipo === 'preview' ? 'cobalto' : 'cyan'}>{c.tipo}</Badge></Table.Td>
                  <Table.Td>
                    {c.tipo === 'preview'
                      ? <Text size="xs" c="dimmed">PREVIEW</Text>
                      : <Select size="xs" w={130} aria-label={`Marcación de ${c.campaignId}`} data={['PREDICTIVA', 'ROBOT', 'BLASTER']}
                        value={c.tipoMarcacion} allowDeselect={false}
                        onChange={(v) => v && v !== c.tipoMarcacion && cambiar(c, 'marcacion', { tipo: v }, `${c.campaignId}: marcación ${v}.`)} />}
                  </Table.Td>
                  <Table.Td>
                    <Switch size="sm" aria-label={`${c.campaignId} activa hoy`} checked={c.activaHoy}
                      onChange={(e) => cambiar(c, 'activa', { activa: e.currentTarget.checked },
                        e.currentTarget.checked ? `${c.campaignId} entra al cierre de hoy.` : `${c.campaignId} ya no está activa hoy.`)} />
                  </Table.Td>
                  <Table.Td><Text size="xs" c="dimmed">{fechaHora(c.agregadaEn)} · {c.agregadaPor}</Text></Table.Td>
                  <Table.Td>
                    <Group justify="flex-end">
                      <Button size="compact-xs" color="red" variant="subtle" leftSection={<IconTrash size={14} />} onClick={() => quitar(c)}>Quitar</Button>
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Tabla>
          ))}
      </Seccion>
      <AgregarCampanas />
    </>
  );
}

function AgregarCampanas() {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const [id, setId] = useState('');
  const [buscando, setBuscando] = useState(false);
  const [encontrada, setEncontrada] = useState<CampanaWolkvox | null>(null);
  const [errorBusqueda, setErrorBusqueda] = useState<unknown>(null);
  const [agregando, setAgregando] = useState<string | null>(null);
  const disponibles = useQuery({
    queryKey: ['operacion', op.id, 'campanas', 'wolkvox'],
    queryFn: () => api.get<CampanaWolkvox[]>(`/operaciones/${op.id}/campanas/wolkvox`),
  });

  const buscar = async () => {
    const valor = id.trim();
    if (!valor) return;
    setBuscando(true);
    setEncontrada(null);
    setErrorBusqueda(null);
    try {
      setEncontrada(await api.get<CampanaWolkvox>(`/operaciones/${op.id}/campanas/wolkvox/${encodeURIComponent(valor)}`));
    } catch (e) {
      setErrorBusqueda(e);
    } finally {
      setBuscando(false);
    }
  };

  const agregar = async (campaignId: string) => {
    setAgregando(campaignId);
    try {
      const c = await api.post<Campana>(`/operaciones/${op.id}/campanas`, { campaignId });
      aviso(`Campaña ${c.campaignId} · ${c.nombre} agregada.`, 'exito');
      setEncontrada(null);
      setId('');
      await recargar(op.id);
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setAgregando(null);
    }
  };

  return (
    <Seccion titulo="Agregar campañas">
      <Group align="flex-end" gap="xs">
        <TextInput label="Por ID de campaña" placeholder="Ej. 1021" inputMode="numeric" w={180} value={id}
          onChange={(e) => setId(e.currentTarget.value)} onKeyDown={(e) => { if (e.key === 'Enter') buscar(); }} />
        <Button variant="default" leftSection={<IconSearch size={16} />} loading={buscando} onClick={buscar}>Buscar ID</Button>
      </Group>
      {errorBusqueda !== null && <CajaError error={errorBusqueda} />}
      {encontrada && (
        <Group gap="sm" p="sm" bg="var(--mantine-color-default-hover)" style={{ borderRadius: 'var(--mantine-radius-md)' }}>
          <Text size="sm"><b>{encontrada.campaignId} · {encontrada.nombre}</b> · {encontrada.tipoWolkvox || 'tipo desconocido'} · estado {encontrada.estado || '—'}</Text>
          <Button size="xs" leftSection={<IconPlus size={14} />} loading={agregando === encontrada.campaignId}
            onClick={() => agregar(encontrada.campaignId)}>Agregar</Button>
        </Group>
      )}

      <Stack gap={4}>
        <Text fw={600} size="sm">O elige de las campañas que Wolkvox tiene para esta operación</Text>
        {disponibles.isPending && <Cargando texto="Consultando la lista de campañas en Wolkvox…" />}
        {disponibles.isError && (
          <>
            <CajaError error={disponibles.error} />
            <Text size="xs" c="dimmed">Puedes seguir agregando campañas por ID.</Text>
          </>
        )}
        {disponibles.data && (disponibles.data.length === 0
          ? <Text size="sm" c="dimmed">Todas las campañas que muestra Wolkvox ya están registradas.</Text>
          : (
            <Tabla columnas={['ID', 'Campaña', 'Tipo', 'Estado', 'Registros', '']}>
              {disponibles.data.map((c) => (
                <Table.Tr key={c.campaignId}>
                  <Table.Td>{c.campaignId}</Table.Td>
                  <Table.Td>{c.nombre}</Table.Td>
                  <Table.Td>{c.tipoWolkvox}</Table.Td>
                  <Table.Td>{c.estado}</Table.Td>
                  <Table.Td className="numero">{c.registros}</Table.Td>
                  <Table.Td>
                    <Group justify="flex-end">
                      <Button size="compact-xs" variant="light" leftSection={<IconPlus size={14} />}
                        loading={agregando === c.campaignId} onClick={() => agregar(c.campaignId)}>Agregar</Button>
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Tabla>
          ))}
      </Stack>
    </Seccion>
  );
}
