import { useState } from 'react';
import { Button, Group, Select, Stack } from '@mantine/core';
import { IconPlugConnected } from '@tabler/icons-react';
import { api } from '../api/cliente';
import { DIVISIONES, type ResultadoConexion } from '../api/tipos';
import { CajaError, Mensaje } from './Mensajes';

export const PERIODICIDADES = [5, 10, 15, 20, 30, 60];

export function SelectorPeriodicidad({ valor, alCambiar }: { valor: number; alCambiar: (v: number) => void }) {
  const opciones = PERIODICIDADES.includes(valor) ? PERIODICIDADES : [...PERIODICIDADES, valor].sort((a, b) => a - b);
  return (
    <Select
      label="Reporte automático"
      description="En horas fijas: con 15 minutos, a las :00, :15, :30 y :45."
      data={opciones.map((m) => ({ value: String(m), label: `Cada ${m} minutos` }))}
      value={String(valor)}
      onChange={(v) => v && alCambiar(Number(v))}
      allowDeselect={false}
    />
  );
}

export function SelectorDivision({ valor, alCambiar }: { valor: string | null; alCambiar: (v: string) => void }) {
  return (
    <Select
      label="División"
      description="De esta división se toma la planta activa: ASSET, ACTIVITY o SEP."
      placeholder="Elige una división"
      data={DIVISIONES}
      value={valor}
      onChange={(v) => v && alCambiar(v)}
      allowDeselect={false}
      required
    />
  );
}

/** Botón "Probar conexión con Wolkvox" con su resultado debajo. */
export function ProbarConexion({ ruta, servidor, token }: { ruta: string; servidor: string; token: string }) {
  const [estado, setEstado] = useState<{ cargando: boolean; r?: ResultadoConexion; error?: unknown }>({ cargando: false });
  const probar = async () => {
    setEstado({ cargando: true });
    try {
      setEstado({ cargando: false, r: await api.post<ResultadoConexion>(ruta, { servidorWolkvox: servidor, token }) });
    } catch (error) {
      setEstado({ cargando: false, error });
    }
  };
  return (
    <Stack gap="xs">
      <Group>
        <Button variant="default" leftSection={<IconPlugConnected size={16} />} loading={estado.cargando} onClick={probar}>
          Probar conexión con Wolkvox
        </Button>
      </Group>
      {estado.r && (
        <Mensaje tipo={estado.r.ok ? 'exito' : 'error'} titulo={estado.r.mensaje}
          lista={estado.r.estados?.length ? ['Estados que llegaron: ' + estado.r.estados.join(', ')] : []} />
      )}
      {estado.error !== undefined && <CajaError error={estado.error} />}
    </Stack>
  );
}
