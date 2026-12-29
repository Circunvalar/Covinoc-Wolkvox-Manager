import { useState } from 'react';
import { Button, Group, Progress, SegmentedControl, Stack, Text, TextInput, Title } from '@mantine/core';
import { IconPlus, IconSearch } from '@tabler/icons-react';
import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api } from '../api/cliente';
import { DIVISIONES, type Division, type Operacion } from '../api/tipos';
import { CajaError, Cargando } from '../componentes/Mensajes';
import { Encabezado } from '../componentes/Pagina';
import { hora } from '../lib/formato';

type FiltroDivision = 'TODAS' | Division | 'SIN';

const NOMBRES: Record<Division, string> = { ASSET: 'Asset', ACTIVITY: 'Activity', SEP: 'SEP' };

/** Panel principal: las operaciones en cuadros pequeños, agrupadas por división. Un clic abre la operación. */
export function Panel() {
  const consulta = useQuery({
    queryKey: ['operaciones'],
    queryFn: () => api.get<Operacion[]>('/operaciones'),
    refetchInterval: 30000, // se actualiza sola para ver los reportes automáticos
  });
  const [texto, setTexto] = useState('');
  const [division, setDivision] = useState<FiltroDivision>('TODAS');

  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) return <CajaError error={consulta.error} />;
  const operaciones = ordenar(consulta.data);
  const nueva = <Button component={Link} to="/nueva" leftSection={<IconPlus size={16} />}>Nueva operación</Button>;

  if (!operaciones.length) {
    return (
      <Stack gap="lg">
        <Encabezado titulo="Operaciones" acciones={nueva} />
        <Stack align="flex-start" gap="xs" className="seccion">
          <Title order={2}>Todavía no hay operaciones</Title>
          <Text c="dimmed" size="sm">Crea la primera con el servidor y el token de Wolkvox de tu operación.</Text>
          <Button component={Link} to="/nueva" mt="xs">Crear la primera operación</Button>
        </Stack>
      </Stack>
    );
  }

  const hayVacias = operaciones.some((o) => !o.division);
  const opciones = [
    { value: 'TODAS', label: 'Todas' },
    ...DIVISIONES.map((d) => ({ value: d, label: NOMBRES[d] })),
    ...(hayVacias ? [{ value: 'SIN', label: 'Sin división' }] : []),
  ];
  const visibles = filtrarOperaciones(operaciones, texto, division);

  return (
    <Stack gap="lg">
      <Group justify="space-between" align="flex-end" wrap="wrap" gap="md">
        <Stack gap={4}>
          <Title order={1}>Operaciones</Title>
          <Text c="dimmed" size="sm">Haz clic en una operación para abrirla.</Text>
        </Stack>
        <Group gap="xs" wrap="wrap">
          <TextInput placeholder="Buscar operación o servidor" aria-label="Buscar operación o servidor" w={260}
            leftSection={<IconSearch size={15} />} value={texto} onChange={(e) => setTexto(e.currentTarget.value)} />
          <SegmentedControl data={opciones} value={division} onChange={(v) => setDivision(v as FiltroDivision)}
            aria-label="Filtrar por división" />
          {nueva}
        </Group>
      </Group>

      <Resumen operaciones={operaciones} />

      {!visibles.length && <Text c="dimmed" size="sm">Ninguna operación coincide con la búsqueda.</Text>}
      {[...DIVISIONES, null].map((d) => {
        const lista = visibles.filter((o) => (o.division ?? null) === d);
        if (!lista.length) return null;
        return (
          <section key={d ?? 'sin'} className={`grupo-division ${claseDivision(d)}`} aria-label={d ? NOMBRES[d] : 'Sin división'}>
            <div className="titulo-division">
              <h2>{d ? NOMBRES[d] : 'Sin división'}</h2>
              <small>{d ? (lista.length === 1 ? '1 operación' : `${lista.length} operaciones`) : 'Elige su división en "Datos de la operación"'}</small>
            </div>
            <div className="cuadros">
              {lista.map((op) => <Cuadro key={op.id} op={op} />)}
            </div>
          </section>
        );
      })}
    </Stack>
  );
}

export function claseDivision(division: string | null | undefined) {
  return `division-${(division ?? 'ninguna').toLowerCase()}`;
}

function ordenar(lista: Operacion[]) {
  const posicion = (o: Operacion) => (o.division ? DIVISIONES.indexOf(o.division) : DIVISIONES.length);
  return [...lista].sort((x, y) => posicion(x) - posicion(y) || x.nombre.localeCompare(y.nombre, 'es'));
}

const sinTildes = (s: string) => s.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

/** Operaciones que coinciden con lo escrito (nombre, servidor o vehículo) y con la división elegida. */
export function filtrarOperaciones(lista: Operacion[], texto: string, division: FiltroDivision): Operacion[] {
  const buscado = sinTildes(texto.trim());
  return lista.filter((o) => {
    if (division === 'SIN' ? o.division : division !== 'TODAS' && o.division !== division) return false;
    if (!buscado) return true;
    return [o.nombre, o.servidorWolkvox, o.vehiculo ?? ''].some((v) => sinTildes(v).includes(buscado));
  });
}

/** Lo que le falta a la operación para que las alertas funcionen bien. */
export function pendientesAlertas(op: Operacion): string[] {
  const p: string[] = [];
  if (!op.agentesPlanta && op.plantaOrigen !== 'BASE_DATOS') p.push('Planta activa sin cargar');
  if (!op.skillsSeleccionadas.length) p.push('Sin skills seleccionadas (se reporta todo)');
  if (op.enviarTeams && !op.tieneWebhook) p.push('Sin enlace de Teams');
  if (!op.reglasActivas) p.push('Sin reglas activas');
  if (!op.division) p.push('Sin división');
  else if (!op.vehiculo) p.push('Sin vehículo');
  return p;
}

export interface EstadoCuadro { tipo: 'ok' | 'aviso' | 'error' | 'apagado'; texto: string }

/** El aviso corto de cada cuadro: error del último reporte, apagadas, falta algo o cada cuánto se reporta. */
export function estadoCuadro(op: Operacion): EstadoCuadro {
  if (op.ultimoReporte?.estado === 'ERROR') return { tipo: 'error', texto: 'Error en el último reporte' };
  if (!op.activa) return { tipo: 'apagado', texto: 'Alertas apagadas' };
  if (!op.agentesPlanta && op.plantaOrigen !== 'BASE_DATOS') return { tipo: 'aviso', texto: 'Falta la planta' };
  if (op.enviarTeams && !op.tieneWebhook) return { tipo: 'aviso', texto: 'Falta el enlace de Teams' };
  if (!op.reglasActivas) return { tipo: 'aviso', texto: 'Sin reglas activas' };
  const proximo = op.proximoReporte ? `, próximo ${hora(op.proximoReporte)}` : '';
  return { tipo: 'ok', texto: `Cada ${op.periodicidadMinutos} min${proximo}` };
}

function Resumen({ operaciones }: { operaciones: Operacion[] }) {
  const total = operaciones.reduce((s, o) => s + o.campanas.total, 0);
  const exportadas = operaciones.reduce((s, o) => s + o.campanas.exportadasHoy, 0);
  const activas = operaciones.filter((o) => o.activa).length;
  const errores = operaciones.filter((o) => o.ultimoReporte?.estado === 'ERROR').length;
  return (
    <p className="resumen-dia" aria-label="Resumen del día">
      <span><b>{operaciones.length}</b>{operaciones.length === 1 ? 'operación' : 'operaciones'}</span>
      <span><b>{activas}</b>con alertas encendidas</span>
      <span><b>{exportadas} de {total}</b>campañas exportadas hoy</span>
      {errores > 0 && <span><b>{errores}</b>{errores === 1 ? 'reporte con error' : 'reportes con error'}</span>}
    </p>
  );
}

function Cuadro({ op }: { op: Operacion }) {
  const estado = estadoCuadro(op);
  const { total, exportadasHoy } = op.campanas;
  return (
    <Link to={`/operacion/${op.id}`} className={`cuadro ${claseDivision(op.division)}`}
      aria-label={`${op.nombre}, servidor ${op.servidorWolkvox}. ${estado.texto}. Exportes ${exportadasHoy} de ${total}. Cargues hoy ${op.carguesHoy}.`}>
      <span className="cuadro-cabeza">
        <span className="cuadro-nombre" title={op.nombre}>{op.nombre}</span>
        <span className="cuadro-servidor">{op.servidorWolkvox}</span>
      </span>
      <span className={`estado ${estado.tipo}`} title={estado.tipo === 'error' ? op.ultimoReporte?.motivoError ?? '' : undefined}>
        {estado.texto}
      </span>
      <span className="cuadro-pie">
        <span className="cuadro-exportes">
          Exportes <b>{exportadasHoy}/{total}</b>
          <Progress className="barrita" value={total ? (exportadasHoy / total) * 100 : 0} size={5} aria-hidden />
        </span>
        <span>Cargues <b>{op.carguesHoy}</b></span>
      </span>
    </Link>
  );
}
