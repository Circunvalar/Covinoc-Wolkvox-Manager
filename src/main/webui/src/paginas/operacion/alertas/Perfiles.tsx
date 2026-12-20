import { useState } from 'react';
import { Badge, Button, Card, Group, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconDeviceFloppy, IconPlayerPlay } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../../../api/cliente';
import type { Perfil, PerfilesOperacion } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { confirmar } from '../../../componentes/confirmar';
import { CajaError, Cargando } from '../../../componentes/Mensajes';
import { Datos, Seccion } from '../../../componentes/Pagina';
import { fechaHora } from '../../../lib/formato';
import { useOperacion, useRecargarOperacion } from '../contexto';

/** Perfiles: 3 configuraciones guardadas (reglas, skills y envío a Teams) para cambiar rápido. */
export function Perfiles() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'perfiles'],
    queryFn: () => api.get<PerfilesOperacion>(`/operaciones/${op.id}/perfiles`),
  });
  return (
    <>
      <Seccion titulo="Perfiles de alertas"
        descripcion="Cada operación tiene 3 perfiles. Un perfil guarda las reglas de tiempo, las skills que se reportan y si se envía a Teams. Al aplicarlo, esa configuración reemplaza la actual. Si después cambias las reglas o las skills a mano, el perfil deja de estar activo hasta que lo vuelvas a guardar o aplicar." />
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {consulta.data && (
        <div className="grilla-tarjetas">
          {consulta.data.perfiles.map((p) => <TarjetaPerfil key={`${p.numero}-${p.actualizadoEn}-${p.activo}`} p={p} />)}
        </div>
      )}
    </>
  );
}

function TarjetaPerfil({ p }: { p: Perfil }) {
  const op = useOperacion();
  const cliente = useQueryClient();
  const recargar = useRecargarOperacion();
  const [nombre, setNombre] = useState(p.nombre);
  const [ocupado, setOcupado] = useState<string | null>(null);

  const accion = async (clave: string, fn: () => Promise<PerfilesOperacion>, exito: string) => {
    setOcupado(clave);
    try {
      cliente.setQueryData(['operacion', op.id, 'perfiles'], await fn());
      aviso(exito, 'exito');
      await recargar(op.id);
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setOcupado(null);
    }
  };

  const ruta = `/operaciones/${op.id}/perfiles/${p.numero}`;
  return (
    <Card withBorder padding="lg" radius="md" className={p.activo ? 'tarjeta-perfil-activo' : undefined}>
      <Stack gap="sm">
        <Group justify="space-between">
          <Title order={4}>Perfil {p.numero}</Title>
          {p.activo && <Badge color="teal" variant="light">Activo</Badge>}
        </Group>
        <Group gap="xs" wrap="nowrap">
          <TextInput aria-label={`Nombre del perfil ${p.numero}`} maxLength={60} value={nombre} flex={1}
            onChange={(e) => setNombre(e.currentTarget.value)} />
          <Button variant="default" size="sm" loading={ocupado === 'nombre'} disabled={nombre === p.nombre}
            onClick={() => accion('nombre', () => api.put(`${ruta}/nombre`, { nombre }), 'Perfil renombrado.')}>Renombrar</Button>
        </Group>
        {p.configurado
          ? (
            <Datos filas={[
              ['Reglas', `${p.reglasActivas} activas (${p.reglasEstados} de estado, ${p.reglasMetricas} de métrica)`],
              ['Skills', p.skills.length ? p.skills.join(', ') : 'Todas (sin filtro)'],
              ['Teams', p.enviarTeams ? 'Se envía' : 'No se envía'],
              ['Guardado', `${fechaHora(p.actualizadoEn)}${p.actualizadoPor ? ' · ' + p.actualizadoPor : ''}`],
            ]} />
          )
          : <Text size="sm" c="dimmed">Vacío. Configura las reglas y las skills como las quieras y guárdalas aquí.</Text>}
        <Group gap="xs">
          <Button leftSection={<IconPlayerPlay size={16} />} disabled={!p.configurado || p.activo} loading={ocupado === 'aplicar'}
            onClick={async () => {
              if (!await confirmar('Aplicar perfil', `Las reglas, las skills y el envío a Teams de la operación se reemplazarán por los del perfil "${p.nombre}".`,
                { textoBoton: 'Aplicar' })) return;
              accion('aplicar', () => api.post(`${ruta}/aplicar`), `Perfil "${p.nombre}" aplicado.`);
            }}>{p.activo ? 'Aplicado' : 'Aplicar'}</Button>
          <Button variant="default" leftSection={<IconDeviceFloppy size={16} />} loading={ocupado === 'guardar'}
            onClick={async () => {
              if (p.configurado && !await confirmar('Reemplazar perfil',
                `Se guardarán en "${nombre}" las reglas, skills y envío a Teams que tiene ahora la operación.`, { textoBoton: 'Reemplazar' })) return;
              accion('guardar', () => api.put(ruta, { nombre }), 'Configuración guardada en el perfil.');
            }}>{p.configurado ? 'Reemplazar con la actual' : 'Guardar la configuración actual'}</Button>
        </Group>
      </Stack>
    </Card>
  );
}
