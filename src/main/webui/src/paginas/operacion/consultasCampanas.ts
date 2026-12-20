import { useQuery } from '@tanstack/react-query';
import { api } from '../../api/cliente';
import type { Campana } from '../../api/tipos';

export function useCampanas(operacionId: number) {
  return useQuery({
    queryKey: ['operacion', operacionId, 'campanas'],
    queryFn: () => api.get<Campana[]>(`/operaciones/${operacionId}/campanas`),
  });
}
