import { notifications } from '@mantine/notifications';

export type TipoAviso = 'exito' | 'error' | 'info';

/** Aviso flotante en la esquina (se cierra solo). */
export function aviso(texto: string, tipo: TipoAviso = 'info') {
  notifications.show({
    message: texto,
    color: tipo === 'exito' ? 'teal' : tipo === 'error' ? 'red' : 'cobalto',
    autoClose: tipo === 'error' ? 8000 : 4500,
  });
}
