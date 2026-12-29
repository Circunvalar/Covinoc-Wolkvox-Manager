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
import { EnvioYTarjeta, PlantaYSkills, ReglasYPerfiles, Seguimiento } from './paginas/operacion/alertas/PestanasAlertas';
import { Apartado } from './paginas/operacion/Apartado';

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
          {
            element: <Apartado titulo="Campañas y exportes" descripcion="Las campañas de Wolkvox de esta operación y sus exportes del día."
              pestanas={(b) => [[`${b}/campanas`, 'Campañas'], [`${b}/exportes`, 'Exportes del día']]} />,
            children: [
              { path: 'campanas', element: <Campanas /> },
              { path: 'exportes', element: <Exportes /> },
            ],
          },
          {
            element: <Apartado titulo="Avance preview" descripcion="Avance de las campañas preview y su envío a Teams."
              pestanas={(b) => [[`${b}/avance`, 'Campañas y envío', true], [`${b}/avance/mensaje`, 'Mensaje de Teams']]} />,
            children: [
              { path: 'avance', element: <Avance /> },
              { path: 'avance/mensaje', element: <AvanceMensaje /> },
            ],
          },
          {
            path: 'alertas',
            element: <MarcoAlertas />,
            children: [
              { index: true, element: <Navigate to="envio" replace /> },
              { path: 'envio', element: <EnvioYTarjeta /> },
              { path: 'planta', element: <PlantaYSkills /> },
              { path: 'reglas', element: <ReglasYPerfiles /> },
              { path: 'seguimiento', element: <Seguimiento /> },
              // Pantallas que ahora son parte de una pestaña
              { path: 'tarjeta', element: <Navigate to="../envio" replace /> },
              { path: 'skills', element: <Navigate to="../planta" replace /> },
              { path: 'perfiles', element: <Navigate to="../reglas" replace /> },
              ...['reportes', 'excepciones', 'desconexiones'].map((p) => ({ path: p, element: <Navigate to="../seguimiento" replace /> })),
            ],
          },
          {
            element: <Apartado titulo="Cargue de listas" descripcion="Carga las bases de la carpeta en las campañas de Wolkvox." />,
            children: [{ path: 'cargue', element: <Cargue /> }],
          },
          {
            element: <Apartado titulo="Datos de la operación" descripcion="Nombre, división, servidor y token de Wolkvox." />,
            children: [{ path: 'datos', element: <DatosOperacion /> }],
          },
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
