import { createHashRouter, Navigate } from 'react-router';
import { Marco } from './Marco';
import { Panel } from './paginas/Panel';
import { NuevaOperacion } from './paginas/NuevaOperacion';
import { Configuracion } from './paginas/Configuracion';
import { Usuarios } from './paginas/Usuarios';
import { CambiarClave } from './paginas/CambiarClave';
import { NoEncontrada } from './paginas/NoEncontrada';
import { MarcoOperacion } from './paginas/operacion/MarcoOperacion';
import { Campanas } from './paginas/operacion/Campanas';
import { Exportes } from './paginas/operacion/Exportes';
import { Avance } from './paginas/operacion/Avance';
import { AvanceMensaje } from './paginas/operacion/AvanceMensaje';
import { DatosOperacion } from './paginas/operacion/DatosOperacion';
import { Cargue } from './paginas/operacion/Cargue';
import { Bitacora } from './paginas/Bitacora';
import { MarcoAlertas } from './paginas/operacion/alertas/MarcoAlertas';
import { Envio } from './paginas/operacion/alertas/Envio';
import { Planta } from './paginas/operacion/alertas/Planta';
import { Skills } from './paginas/operacion/alertas/Skills';
import { Reglas } from './paginas/operacion/alertas/Reglas';
import { Perfiles } from './paginas/operacion/alertas/Perfiles';
import { Tarjeta } from './paginas/operacion/alertas/Tarjeta';
import { Reportes } from './paginas/operacion/alertas/Reportes';
import { Excepciones } from './paginas/operacion/alertas/Excepciones';
import { Desconexiones } from './paginas/operacion/alertas/Desconexiones';

/**
 * Rutas con # (p. ej. /#/operacion/3/exportes): el servidor siempre entrega la misma página y no
 * hace falta configurar nada en Quarkus para cada pantalla.
 */
export const enrutador = createHashRouter([
  {
    element: <Marco />,
    children: [
      { index: true, element: <Panel /> },
      { path: 'nueva', element: <NuevaOperacion /> },
      { path: 'configuracion', element: <Configuracion /> },
      { path: 'bitacora', element: <Bitacora /> },
      { path: 'usuarios', element: <Usuarios /> },
      { path: 'clave', element: <CambiarClave /> },
      {
        path: 'operacion/:id',
        element: <MarcoOperacion />,
        children: [
          { index: true, element: <Navigate to="campanas" replace /> },
          { path: 'campanas', element: <Campanas /> },
          { path: 'exportes', element: <Exportes /> },
          { path: 'avance', element: <Avance /> },
          { path: 'avance/mensaje', element: <AvanceMensaje /> },
          {
            path: 'alertas',
            element: <MarcoAlertas />,
            children: [
              { index: true, element: <Navigate to="envio" replace /> },
              { path: 'envio', element: <Envio /> },
              { path: 'planta', element: <Planta /> },
              { path: 'skills', element: <Skills /> },
              { path: 'reglas', element: <Reglas /> },
              { path: 'perfiles', element: <Perfiles /> },
              { path: 'tarjeta', element: <Tarjeta /> },
              { path: 'reportes', element: <Reportes /> },
              { path: 'excepciones', element: <Excepciones /> },
              { path: 'desconexiones', element: <Desconexiones /> },
            ],
          },
          { path: 'cargue', element: <Cargue /> },
          { path: 'datos', element: <DatosOperacion /> },
          // Direcciones de la versión anterior de la página
          { path: 'general', element: <Navigate to="../datos" replace /> },
          ...['planta', 'skills', 'reglas', 'perfiles', 'tarjeta', 'reportes'].map((p) => (
            { path: p, element: <Navigate to={`../alertas/${p}`} replace /> })),
          { path: '*', element: <NoEncontrada /> },
        ],
      },
      { path: '*', element: <NoEncontrada /> },
    ],
  },
]);
