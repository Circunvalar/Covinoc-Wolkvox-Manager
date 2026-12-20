import { useEffect } from 'react';
import { useBlocker } from 'react-router';

/**
 * Si hay cambios sin guardar, pregunta antes de cambiar de pantalla y avisa el navegador al
 * cerrar la pestaña.
 */
export function useProteccionSalida(sucio: boolean, mensaje: string) {
  const bloqueo = useBlocker(({ currentLocation, nextLocation }) =>
    sucio && currentLocation.pathname !== nextLocation.pathname);

  useEffect(() => {
    if (bloqueo.state !== 'blocked') return;
    if (window.confirm(mensaje)) bloqueo.proceed();
    else bloqueo.reset();
  }, [bloqueo, mensaje]);

  useEffect(() => {
    if (!sucio) return;
    const antesDeSalir = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      e.returnValue = '';
    };
    window.addEventListener('beforeunload', antesDeSalir);
    return () => window.removeEventListener('beforeunload', antesDeSalir);
  }, [sucio]);
}
