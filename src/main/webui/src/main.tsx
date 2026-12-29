import '@fontsource-variable/public-sans';
import '@mantine/core/styles.css';
import '@mantine/notifications/styles.css';
import 'virtual:variables-tema.css';
import './estilos/app.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { RouterProvider } from 'react-router';
import { Proveedores } from './Proveedores';
import { enrutador } from './rutas';

createRoot(document.getElementById('raiz')!).render(
  <StrictMode>
    <Proveedores>
      <RouterProvider router={enrutador} />
    </Proveedores>
  </StrictMode>,
);
