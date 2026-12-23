import { useState, type FormEvent } from 'react';
import { Anchor, Badge, Button, Checkbox, Group, PasswordInput, Select, Stack, Switch, Table, Text, TextInput } from '@mantine/core';
import { IconBrandTeams, IconDownload } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api, textoError } from '../../api/cliente';
import type { CampanaAvance, ConfigAvance, EnvioAvance, ModoAvance } from '../../api/tipos';
import { aviso } from '../../componentes/avisos';
import { CajaError, Cargando, Mensaje, type TipoMensaje } from '../../componentes/Mensajes';
import { Datos, Seccion } from '../../componentes/Pagina';
import { Tabla } from '../../componentes/Tabla';
import { fechaHora } from '../../lib/formato';
import { useOperacion } from './contexto';

const MODOS: { value: ModoAvance; label: string }[] = [
  { value: 'DETECTAR', label: 'Detectar automáticamente' },
  { value: 'ASIGNADA', label: 'Asignada' },
  { value: 'FREE', label: 'Free' },
];

const FRECUENCIAS = ['15', '20', '30', '60', '120', '180', '240'].map((m) => ({
  value: m, label: Number(m) < 60 ? `cada ${m} minutos` : `cada ${Number(m) / 60} hora(s)`,
}));

interface Resultado {
  tipo: TipoMensaje;
  titulo: string;
  lista: string[];
}

function useAvance(operacionId: number) {
  return useQuery({
    queryKey: ['operacion', operacionId, 'avance'],
    queryFn: () => api.get<ConfigAvance>(`/operaciones/${operacionId}/avance`),
  });
}

/**
 * Avance de campañas preview: cuánto ha gestionado cada agente (cargados, pendientes, gestionados y %),
 * en Excel o como tabla en Teams, de una campaña o del avance general de las campañas marcadas.
 */
export function Avance() {
  const op = useOperacion();
  const consulta = useAvance(op.id);
  const cliente = useQueryClient();
  const [ocupado, setOcupado] = useState<string | null>(null);
  const [resultado, setResultado] = useState<Resultado | null>(null);
  const [error, setError] = useState<unknown>(null);

  const actualizar = (c: ConfigAvance) => cliente.setQueryData(['operacion', op.id, 'avance'], c);

  const cambiarCampana = async (c: CampanaAvance, cambio: Partial<CampanaAvance>) => {
    const nueva = { ...c, ...cambio };
    const antes = cliente.getQueryData<ConfigAvance>(['operacion', op.id, 'avance']);
    // Se ve al instante; si el servidor no lo guarda, vuelve a como estaba
    if (antes) actualizar({ ...antes, campanas: antes.campanas.map((x) => (x.id === c.id ? nueva : x)) });
    try {
      actualizar(await api.put<ConfigAvance>(`/operaciones/${op.id}/avance`, {
        campanas: [{ id: nueva.id, enAvance: nueva.enAvance, modo: nueva.modo }],
      }));
    } catch (e) {
      if (antes) actualizar(antes);
      aviso(textoError(e), 'error');
    }
  };

  const excel = async (clave: string, campanas: number[]) => {
    setOcupado(clave);
    setError(null);
    try {
      const r = await api.descargar(`/operaciones/${op.id}/avance/excel`, { campanas });
      const avisos = leerAvisos(r.cabeceras.get('X-Avance-Avisos'));
      setResultado(avisos.length ? { tipo: 'aviso', titulo: `Descargado con avisos: ${r.nombre}`, lista: avisos } : null);
      aviso(`Descargado: ${r.nombre}`, 'exito');
    } catch (e) {
      setError(e);
    } finally {
      setOcupado(null);
    }
  };

  const teams = async (clave: string, campanas: number[]) => {
    setOcupado(clave);
    setError(null);
    try {
      const r = await api.post<EnvioAvance>(`/operaciones/${op.id}/avance/teams`, { campanas });
      setResultado({
        tipo: r.avisos.length ? 'aviso' : 'exito',
        titulo: `Enviado a Teams: ${r.mensajes} mensaje(s), ${r.campanas} campaña(s), ${r.agentes} agente(s)`,
        lista: r.avisos,
      });
      aviso('Avance enviado a Teams.', 'exito');
    } catch (e) {
      setError(e);
    } finally {
      setOcupado(null);
      await consulta.refetch();
    }
  };

  const datos = consulta.data;
  const marcadas = datos?.campanas.filter((c) => c.enAvance).length ?? 0;

  return (
    <>
      <Seccion
        titulo="Avance preview"
        descripcion={<>Cuántos registros tiene cada agente, cuántos le faltan y cuántos ha gestionado, cruzado con la planta activa
          para sacar su nombre y coordinador. Un registro está gestionado si ya tiene código de gestión (no está en CLEAN).
          El Excel se descarga solo en este equipo.</>}
        acciones={datos && datos.campanas.length > 0 && (
          <>
            <Button variant="default" leftSection={<IconDownload size={16} />} disabled={!marcadas || ocupado !== null}
              loading={ocupado === 'excel-general'} onClick={() => excel('excel-general', [])}>Excel avance general</Button>
            <Button leftSection={<IconBrandTeams size={16} />} disabled={!marcadas || ocupado !== null}
              loading={ocupado === 'teams-general'} onClick={() => teams('teams-general', [])}>Enviar avance general a Teams</Button>
          </>
        )}
      >
        {consulta.isPending && <Cargando />}
        {consulta.isError && <CajaError error={consulta.error} />}
        {resultado && <Mensaje tipo={resultado.tipo} titulo={resultado.titulo} lista={resultado.lista} />}
        {error !== null && <CajaError error={error} />}
        {datos && datos.campanas.length === 0 && (
          <Text size="sm" c="dimmed">
            Esta operación no tiene campañas preview. <Anchor component={Link} to={`/operacion/${op.id}/campanas`}>Agrégalas en Campañas</Anchor>.
          </Text>
        )}
        {datos && datos.campanas.length > 0 && (
          <Stack gap="xs">
            <Text size="sm" c="dimmed">
              El avance general junta las campañas marcadas ({marcadas} de {datos.campanas.length}). Con "Detectar automáticamente",
              la base es asignada si hay registros sin gestionar que ya tienen agente; si no, es free.
            </Text>
            <Tabla columnas={['Avance general', 'ID', 'Campaña', 'Tipo de base', '']} anchoMinimo={760}>
              {datos.campanas.map((c) => (
                <Table.Tr key={c.id}>
                  <Table.Td>
                    <Checkbox aria-label={`Incluir ${c.campaignId} en el avance general`} checked={c.enAvance}
                      onChange={(e) => cambiarCampana(c, { enAvance: e.currentTarget.checked })} />
                  </Table.Td>
                  <Table.Td fw={700}>{c.campaignId}</Table.Td>
                  <Table.Td>{c.nombre}</Table.Td>
                  <Table.Td>
                    <Select size="xs" w={210} data={MODOS} value={c.modo} allowDeselect={false} aria-label={`Tipo de base de ${c.campaignId}`}
                      onChange={(v) => v && cambiarCampana(c, { modo: v as ModoAvance })} />
                  </Table.Td>
                  <Table.Td>
                    <Group justify="flex-end" gap="xs" wrap="nowrap">
                      <Button size="xs" variant="default" leftSection={<IconDownload size={14} />} disabled={ocupado !== null}
                        loading={ocupado === `excel-${c.id}`} onClick={() => excel(`excel-${c.id}`, [c.id])}>Excel</Button>
                      <Button size="xs" variant="light" leftSection={<IconBrandTeams size={14} />} disabled={ocupado !== null}
                        loading={ocupado === `teams-${c.id}`} onClick={() => teams(`teams-${c.id}`, [c.id])}>Teams</Button>
                    </Group>
                  </Table.Td>
                </Table.Tr>
              ))}
            </Tabla>
          </Stack>
        )}
      </Seccion>
      {datos && <EnvioAutomatico key={JSON.stringify([datos.automatico, datos.cadaMinutos, datos.horaInicio, datos.horaFin, datos.enlacePropio])}
        datos={datos} alGuardar={actualizar} />}
    </>
  );
}

function EnvioAutomatico({ datos, alGuardar }: { datos: ConfigAvance; alGuardar: (c: ConfigAvance) => void }) {
  const op = useOperacion();
  const [automatico, setAutomatico] = useState(datos.automatico);
  const [cada, setCada] = useState(String(datos.cadaMinutos));
  const [inicio, setInicio] = useState(datos.horaInicio);
  const [fin, setFin] = useState(datos.horaFin);
  const [enlace, setEnlace] = useState('');
  const [quitarEnlace, setQuitarEnlace] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const guardar = async (e: FormEvent) => {
    e.preventDefault();
    setGuardando(true);
    setError(null);
    try {
      alGuardar(await api.put<ConfigAvance>(`/operaciones/${op.id}/avance`, {
        automatico, cadaMinutos: Number(cada), horaInicio: inicio, horaFin: fin, enlace, quitarEnlace,
      }));
      aviso('Cambios guardados.', 'exito');
    } catch (err) {
      setError(err);
    } finally {
      setGuardando(false);
    }
  };

  const destino = datos.enlacePropio ? 'su propio enlace de Teams' : datos.hayEnlaceAlertas ? 'el mismo enlace de las alertas' : 'sin enlace de Teams';
  return (
    <Seccion titulo="Envío automático a Teams"
      descripcion={<>Envía la tabla del avance general (las campañas marcadas) al grupo de Teams en horas fijas del reloj, solo dentro del horario.
        Para cambiar cómo se ve (por asesor o por coordinador, columnas, colores…) ve a{' '}
        <Anchor component={Link} to={`/operacion/${op.id}/avance/mensaje`}>Mensaje de Teams</Anchor>.</>}>
      <Datos filas={[
        ['Estado', datos.automatico
          ? <Badge color="teal" variant="light">Activo · {FRECUENCIAS.find((f) => f.value === String(datos.cadaMinutos))?.label ?? `cada ${datos.cadaMinutos} min`}</Badge>
          : <Badge color="gray" variant="light">Apagado</Badge>],
        ['Se envía a', destino],
        ['Próximo envío', datos.automatico && datos.proximoEnvio ? fechaHora(datos.proximoEnvio) : '—'],
        ['Último envío', datos.ultimoEnvio ? `${fechaHora(datos.ultimoEnvio)} · ${datos.ultimoResultado ?? ''}` : 'sin envíos todavía'],
      ]} />
      <form onSubmit={guardar} noValidate>
        <Stack>
          <Switch label="Enviar el avance general automáticamente" checked={automatico}
            onChange={(e) => setAutomatico(e.currentTarget.checked)} />
          <Group grow align="flex-start">
            <Select label="Frecuencia" data={FRECUENCIAS} value={cada} allowDeselect={false} onChange={(v) => v && setCada(v)} />
            <TextInput label="Desde" type="time" value={inicio} onChange={(e) => setInicio(e.currentTarget.value)} />
            <TextInput label="Hasta" type="time" value={fin} onChange={(e) => setFin(e.currentTarget.value)} />
          </Group>
          <PasswordInput label="Enlace de Teams propio del avance (opcional)" maxLength={2000} autoComplete="off"
            description="Déjalo vacío para usar el mismo enlace de las alertas. Se guarda cifrado."
            placeholder={datos.enlacePropio ? 'Guardado. Escribe uno nuevo solo para cambiarlo.' : 'https://...logic.azure.com/...'}
            value={enlace} onChange={(e) => setEnlace(e.currentTarget.value)} />
          {datos.enlacePropio && (
            <Checkbox label="Quitar el enlace propio y usar el de las alertas" checked={quitarEnlace}
              onChange={(e) => setQuitarEnlace(e.currentTarget.checked)} />
          )}
          {error !== null && <CajaError error={error} />}
          <Group><Button type="submit" loading={guardando}>Guardar cambios</Button></Group>
        </Stack>
      </form>
    </Seccion>
  );
}

function leerAvisos(cabecera: string | null): string[] {
  if (!cabecera) return [];
  try {
    const lista = JSON.parse(decodeURIComponent(cabecera));
    return Array.isArray(lista) ? lista.map(String) : [];
  } catch {
    return [];
  }
}
