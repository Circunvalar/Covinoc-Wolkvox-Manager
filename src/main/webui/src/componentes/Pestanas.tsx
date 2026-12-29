import { Link, useLocation } from 'react-router';

/** Una pestaña: dirección completa, texto y si solo se marca con la dirección exacta. */
export type Pestana = [to: string, texto: string, exacta?: boolean];

/** Pestañas que cambian de dirección (se pueden guardar o compartir como enlace). */
export function Pestanas({ pestanas, etiqueta }: { pestanas: Pestana[]; etiqueta: string }) {
  const { pathname } = useLocation();
  return (
    <nav className="pestanas-internas" aria-label={etiqueta}>
      {pestanas.map(([to, texto, exacta]) => {
        const activa = pathname === to || (!exacta && pathname.startsWith(to + '/'));
        return (
          <Link key={to} to={to} className="pestana-interna" aria-current={activa ? 'page' : undefined}>{texto}</Link>
        );
      })}
    </nav>
  );
}
