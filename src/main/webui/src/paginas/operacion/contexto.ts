import { useQueryClient } from '@tanstack/react-query';
import { useOutletContext } from 'react-router';
import type { Operacion } from '../../api/tipos';

export interface ContextoOperacion {
  op: Operacion;
}

/** La operación abierta (la carga MarcoOperacion). */
export function useOperacion(): Operacion {
  return useOutletContext<ContextoOperacion>().op;
}

/** Vuelve a leer la operación y el panel después de un cambio. */
export function useRecargarOperacion() {
  const cliente = useQueryClient();
  return (id: number) => Promise.all([
    cliente.invalidateQueries({ queryKey: ['operacion', id] }),
    cliente.invalidateQueries({ queryKey: ['operaciones'] }),
  ]);
}

/** Datos actuales de la operación para enviar en un PUT (token y webhook vacíos = no cambian). */
export function datosActuales(op: Operacion) {
  return {
    nombre: op.nombre,
    division: op.division ?? '',
    vehiculo: op.vehiculo ?? '',
    servidorWolkvox: op.servidorWolkvox,
    token: '',
    webhookTeams: '',
    quitarWebhook: false,
    periodicidadMinutos: op.periodicidadMinutos,
    activa: op.activa,
    enviarTeams: op.enviarTeams,
    incluirTodosLosAgentes: op.incluirTodosLosAgentes,
    coordinadorDefectoNombre: op.coordinadorDefectoNombre,
    coordinadorDefectoCorreo: op.coordinadorDefectoCorreo,
    version: op.version,
  };
}
