import type { ReactNode } from 'react';
import { MantineProvider } from '@mantine/core';
import { ModalsProvider } from '@mantine/modals';
import { Notifications } from '@mantine/notifications';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ErrorApi } from './api/cliente';
import { tema } from './tema';

export const clienteConsultas = new QueryClient({
  defaultOptions: {
    queries: {
      // Un 401/403/404 no se arregla reintentando
      retry: (intentos, error) => !(error instanceof ErrorApi && error.estado >= 400 && error.estado < 500) && intentos < 2,
      refetchOnWindowFocus: false,
    },
  },
});

/**
 * Mantine sin etiquetas <style> propias (la política de seguridad de la página no las permite):
 * sus variables de color salen de virtual:variables-tema.css y las clases globales de app.css.
 */
export function Proveedores({ children }: { children: ReactNode }) {
  return (
    <QueryClientProvider client={clienteConsultas}>
      <MantineProvider theme={tema} defaultColorScheme="auto" withCssVariables={false} withGlobalClasses={false}>
        {/* lockScroll: el bloqueo del desplazamiento de Mantine mete una etiqueta <style> que la CSP no permite */}
        <ModalsProvider labels={{ confirm: 'Confirmar', cancel: 'Cancelar' }} modalProps={{ lockScroll: false }}>
          <Notifications position="bottom-right" />
          {children}
        </ModalsProvider>
      </MantineProvider>
    </QueryClientProvider>
  );
}
