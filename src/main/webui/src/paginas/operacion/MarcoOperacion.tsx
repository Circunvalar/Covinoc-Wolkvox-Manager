import type { ReactNode } from 'react';
import { Anchor, Stack } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { Link, Outlet, useLocation, useParams } from 'react-router';
import { api } from '../../api/cliente';
import type { Operacion } from '../../api/tipos';
import { CajaError, Cargando } from '../../componentes/Mensajes';
import { claseDivision } from '../Panel';
import type { ContextoOperacion } from './contexto';

const DIVISION: Record<string, string> = { ASSET: 'Asset', ACTIVITY: 'Activity', SEP: 'SEP' };

/** Entrada del menú lateral; se marca cuando la dirección abierta empieza por alguna de `rutas`. */
function Entrada({ to, rutas, texto, dato }: { to: string; rutas: string[]; texto: string; dato?: ReactNode }) {
  const { pathname } = useLocation();
  const activa = rutas.some((r) => pathname === r || pathname.startsWith(r + '/'));
  return (
    <Link to={to} className="menu-enlace" aria-current={activa ? 'page' : undefined}>
      <span>{texto}</span>
      {dato !== undefined && dato !== null && <small>{dato}</small>}
    </Link>
  );
}

/** Página de una operación: menú lateral de cinco apartados y, a la derecha, el apartado abierto. */
export function MarcoOperacion() {
  const id = Number(useParams().id);
  const consulta = useQuery({
    queryKey: ['operacion', id],
    queryFn: () => api.get<Operacion>(`/operaciones/${id}`),
    enabled: Number.isFinite(id),
  });

  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) {
    return (
      <Stack>
        <CajaError error={consulta.error} />
        <Anchor component={Link} to="/">Volver a las operaciones</Anchor>
      </Stack>
    );
  }
  const op = consulta.data;
  const base = `/operacion/${op.id}`;
  const { total, exportadasHoy } = op.campanas;
  const contexto: ContextoOperacion = { op };

  return (
    <div className={`diseno-operacion ${claseDivision(op.division)}`}>
      <nav className="menu-operacion pegajoso" aria-label="Apartados de la operación">
        <div className="menu-cabeza">
          <b className="titulo-division">{op.nombre}</b>
          <span>Servidor {op.servidorWolkvox}{op.division ? `, ${DIVISION[op.division]}` : ''}</span>
        </div>
        <Entrada to={`${base}/campanas`} rutas={[`${base}/campanas`, `${base}/exportes`]} texto="Campañas y exportes"
          dato={total ? `${exportadasHoy}/${total}` : null} />
        <Entrada to={`${base}/cargue`} rutas={[`${base}/cargue`]} texto="Cargue de listas"
          dato={op.carguesHoy ? op.carguesHoy : null} />
        <Entrada to={`${base}/avance`} rutas={[`${base}/avance`]} texto="Avance preview" />
        <Entrada to={`${base}/alertas`} rutas={[`${base}/alertas`]} texto="Alertas" dato={op.activa ? 'Encendidas' : 'Apagadas'} />
        <Entrada to={`${base}/datos`} rutas={[`${base}/datos`]} texto="Datos de la operación" />
      </nav>
      <Stack gap="sm" miw={0}>
        <div className="migas"><Link to="/">Operaciones</Link> › {op.nombre}</div>
        <Outlet context={contexto} />
      </Stack>
    </div>
  );
}
