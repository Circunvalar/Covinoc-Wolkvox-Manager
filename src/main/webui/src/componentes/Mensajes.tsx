import type { ReactNode } from 'react';
import { Alert, Badge, Center, List, Loader, Stack, Text } from '@mantine/core';
import { IconAlertTriangle, IconCircleCheck, IconInfoCircle, IconX } from '@tabler/icons-react';
import { ErrorApi, textoError } from '../api/cliente';
import type { EstadoReporte, ResultadoExporte } from '../api/tipos';

export type TipoMensaje = 'exito' | 'aviso' | 'error' | 'info';

const COLORES: Record<TipoMensaje, string> = { exito: 'teal', aviso: 'yellow', error: 'red', info: 'cobalto' };
const ICONOS: Record<TipoMensaje, ReactNode> = {
  exito: <IconCircleCheck size={18} />,
  aviso: <IconAlertTriangle size={18} />,
  error: <IconX size={18} />,
  info: <IconInfoCircle size={18} />,
};

/** Recuadro con un título y, si hay, una lista de detalles. */
export function Mensaje({ tipo, titulo, lista = [], children }: {
  tipo: TipoMensaje; titulo?: ReactNode; lista?: string[]; children?: ReactNode;
}) {
  return (
    <Alert color={COLORES[tipo]} icon={ICONOS[tipo]} title={titulo} role={tipo === 'error' ? 'alert' : undefined}>
      {lista.length > 0 && (
        <List size="sm" spacing={2}>
          {lista.map((t, i) => <List.Item key={i}>{t}</List.Item>)}
        </List>
      )}
      {children}
    </Alert>
  );
}

/** Error de la API: el mensaje y, si el servidor mandó varios, la lista de problemas. */
export function CajaError({ error }: { error: unknown }) {
  const errores = error instanceof ErrorApi && error.errores.length > 1 ? error.errores : [];
  return <Mensaje tipo="error" titulo={textoError(error)} lista={errores} />;
}

export function Cargando({ texto = 'Cargando…' }: { texto?: string }) {
  return (
    <Center py="xl">
      <Stack align="center" gap="xs">
        <Loader size="sm" />
        <Text size="sm" c="dimmed">{texto}</Text>
      </Stack>
    </Center>
  );
}

const ESTADOS: Record<EstadoReporte, [string, string]> = {
  EXITO: ['Exitoso', 'teal'],
  EXITO_CON_ADVERTENCIAS: ['Exitoso con avisos', 'yellow'],
  PARCIAL: ['Parcial', 'orange'],
  ERROR: ['Error', 'red'],
  OMITIDO: ['No ejecutado', 'gray'],
};

export function InsigniaEstado({ estado }: { estado: EstadoReporte }) {
  const [texto, color] = ESTADOS[estado] ?? [estado, 'gray'];
  return <Badge color={color} variant="light">{texto}</Badge>;
}

export function tipoDeEstado(estado: EstadoReporte): TipoMensaje {
  if (estado === 'EXITO') return 'exito';
  if (estado === 'EXITO_CON_ADVERTENCIAS' || estado === 'PARCIAL') return 'aviso';
  if (estado === 'ERROR') return 'error';
  return 'info';
}

const EXPORTES: Record<ResultadoExporte, [string, string]> = {
  COMPLETO: ['Exportado', 'teal'],
  INCOMPLETO: ['Posiblemente incompleto', 'yellow'],
  ERROR: ['Falló', 'red'],
};

export function InsigniaExporte({ resultado }: { resultado: ResultadoExporte | null }) {
  if (!resultado) return <Badge color="gray" variant="light">Pendiente</Badge>;
  const [texto, color] = EXPORTES[resultado];
  return <Badge color={color} variant="light">{texto}</Badge>;
}

export function InsigniaActiva({ activa }: { activa: boolean }) {
  return activa
    ? <Badge color="teal" variant="dot">Alertas activas</Badge>
    : <Badge color="gray" variant="dot">Alertas apagadas</Badge>;
}
