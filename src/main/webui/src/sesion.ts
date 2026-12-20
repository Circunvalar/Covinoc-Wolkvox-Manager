import { useQuery } from '@tanstack/react-query';
import { api } from './api/cliente';
import type { Sesion } from './api/tipos';

/** Quién está usando la página (usuario, rol y si debe cambiar la clave). */
export function useSesion() {
  return useQuery({
    queryKey: ['sesion'],
    queryFn: () => api.get<Sesion>('/sesion'),
    staleTime: 60 * 1000,
  });
}

export async function cerrarSesion() {
  try {
    await api.post('/acceso/salir');
  } finally {
    location.replace('/login.html');
  }
}
