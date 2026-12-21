import { useState } from 'react';
import { Anchor, Button, Card, Group, Progress, Stack, Text, Title } from '@mantine/core';
import { IconDownload, IconPlayerPlay, IconPlus } from '@tabler/icons-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api, textoError } from '../api/cliente';
import { DIVISIONES, type Operacion, type ResultadoReporte as Resultado } from '../api/tipos';
import { aviso } from '../componentes/avisos';
import { CajaError, Cargando, InsigniaActiva, InsigniaEstado } from '../componentes/Mensajes';
import { Datos, Encabezado } from '../componentes/Pagina';
import { fechaHora, hora } from '../lib/formato';
import { useSesion } from '../sesion';
import { ResultadoReporte } from './operacion/alertas/ResultadoReporte';

/** Panel principal: las operaciones agrupadas por división, con sus campañas y sus alertas. */
export function Panel() {
  const consulta = useQuery({
    queryKey: ['operaciones'],
    queryFn: () => api.get<Operacion[]>('/operaciones'),
    refetchInterval: 30000, // se actualiza sola para ver los reportes automáticos
  });
  const [resultado, setResultado] = useState<Resultado | null>(null);

  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) return <CajaError error={consulta.error} />;
  const operaciones = consulta.data;

  const encabezado = (
    <Encabezado
      titulo="Operaciones"
      descripcion="Cada operación tiene su servidor y token de Wolkvox, sus campañas, sus exportes y sus alertas a Teams."
      acciones={<Button component={Link} to="/nueva" leftSection={<IconPlus size={16} />}>Nueva operación</Button>}
    />
  );

  if (!operaciones.length) {
    return (
      <Stack>
        {encabezado}
        <Card withBorder padding="xl">
          <Stack align="center" gap="sm">
            <Title order={3}>Todavía no hay operaciones</Title>
            <Text c="dimmed">Crea la primera con el servidor y el token de Wolkvox de tu operación.</Text>
            <Button component={Link} to="/nueva">Crear la primera operación</Button>
          </Stack>
        </Card>
      </Stack>
    );
  }

  const ordenadas = ordenar(operaciones);

  return (
    <Stack gap={40}>
      <Jornada operaciones={ordenadas} />
      {resultado && <ResultadoReporte r={resultado} />}
      <div className="columnas-division">
      {[...DIVISIONES, null].map((division) => {
        const lista = ordenadas.filter((o) => (o.division ?? null) === division);
        if (!lista.length) return null;
        return (
          <Stack key={division ?? 'sin'} gap="md" className={claseDivision(division)}>
            <div className="titulo-division">
              <Title order={2}>{division ?? 'Sin división'}</Title>
              <Text c="dimmed" size="sm">
                {division ? (lista.length === 1 ? '1 operación' : `${lista.length} operaciones`) : 'Elige su división en "Datos de la operación"'}
              </Text>
            </div>
            <div className="grilla-tarjetas">
              {lista.map((op) => <TarjetaOperacion key={op.id} op={op} alGenerar={setResultado} />)}
            </div>
          </Stack>
        );
      })}
      </div>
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

function saludo(fecha = new Date()) {
  const h = fecha.getHours();
  return h < 12 ? 'Buenos días' : h < 19 ? 'Buenas tardes' : 'Buenas noches';
}

/**
 * Lo primero que se ve: cómo va el día. Cada cuadro es una campaña (lleno = ya se exportó hoy),
 * agrupadas por operación y pintadas con el color de su división.
 */
function Jornada({ operaciones }: { operaciones: Operacion[] }) {
  const { data: sesion } = useSesion();
  const total = operaciones.reduce((s, o) => s + o.campanas.total, 0);
  const exportadas = operaciones.reduce((s, o) => s + o.campanas.exportadasHoy, 0);
  const activas = operaciones.filter((o) => o.activa).length;
  const nombre = sesion?.nombre ? `, ${sesion.nombre.split(' ')[0]}` : '';
  const hoy = new Intl.DateTimeFormat('es-CO', { weekday: 'long', day: 'numeric', month: 'long' }).format(new Date());

  let estado: string;
  if (!total) estado = 'Todavía no hay campañas registradas: agrégalas en cada operación para exportarlas.';
  else if (exportadas === total) estado = `Las ${total} campañas de hoy ya están exportadas.`;
  else if (exportadas === 0) estado = `Ninguna de las ${total} campañas se ha exportado hoy.`;
  else estado = `Van ${exportadas} de ${total} campañas exportadas hoy.`;
  const divisiones = [...new Set(operaciones.map((o) => o.division ?? null))];

  return (
    <section aria-label="Resumen del día">
      <h1 className="saludo">{saludo()}{nombre}. {estado}</h1>
      <p className="saludo-detalle">
        Hoy es {hoy}. {activas === 0 ? 'Ninguna operación tiene las alertas encendidas.'
          : `${activas} de ${operaciones.length} ${operaciones.length === 1 ? 'operación tiene' : 'operaciones tienen'} las alertas a Teams encendidas.`}
      </p>
      {total > 0 && (
        <>
          <div className="jornada">
            {operaciones.filter((o) => o.campanas.total > 0).map((o) => (
              <Link key={o.id} to={`/operacion/${o.id}/exportes`} className={`jornada-grupo ${claseDivision(o.division)}`}
                aria-label={`${o.nombre}: ${o.campanas.exportadasHoy} de ${o.campanas.total} campañas exportadas hoy`}
                title={`${o.nombre}: ${o.campanas.exportadasHoy} de ${o.campanas.total} exportadas`}>
                <span className="jornada-celdas">
                  {Array.from({ length: o.campanas.total }, (_, i) => (
                    <span key={i} className={i < o.campanas.exportadasHoy ? 'jornada-celda hecha' : 'jornada-celda'} />
                  ))}
                </span>
                <span className="jornada-nombre">{o.nombre}</span>
              </Link>
            ))}
          </div>
          <div className="leyenda">
            {divisiones.map((d) => <span key={d ?? 'sin'} className={claseDivision(d)}><i />{d ?? 'Sin división'}: exportada</span>)}
            <span><i />Pendiente</span>
          </div>
        </>
      )}
    </section>
  );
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

function TarjetaOperacion({ op, alGenerar }: { op: Operacion; alGenerar: (r: Resultado) => void }) {
  const cliente = useQueryClient();
  const generar = useMutation({
    mutationFn: () => api.post<Resultado>(`/operaciones/${op.id}/reportes`),
    onSuccess: (r) => {
      alGenerar(r);
      cliente.invalidateQueries({ queryKey: ['operaciones'] });
    },
    onError: (e) => aviso(textoError(e), 'error'),
  });
  const pendientes = pendientesAlertas(op);
  const ultimo = op.ultimoReporte;
  const { total, exportadasHoy } = op.campanas;

  return (
    <Card withBorder padding="lg" radius="lg" className={`tarjeta-operacion ${claseDivision(op.division)}`}>
      <Stack gap="md">
        <Group justify="space-between" wrap="nowrap" align="flex-start">
          <Anchor component={Link} to={`/operacion/${op.id}`} fw={700} fz="lg" lh={1.3}>{op.nombre}</Anchor>
          <InsigniaActiva activa={op.activa} />
        </Group>
        <div className="operacion-meta">
          <span>Servidor <b>{op.servidorWolkvox}</b></span>
          {op.vehiculo && <span>Vehículo <b>{op.vehiculo}</b></span>}
        </div>

        <div>
          <Group justify="space-between" mb={4}>
            <Text size="sm" fw={600}>Exportes de hoy</Text>
            <Text size="sm" c="dimmed">
              {total ? `${exportadasHoy} de ${total} campañas` : 'Sin campañas registradas'}
            </Text>
          </Group>
          <Progress value={total ? (exportadasHoy / total) * 100 : 0} color="var(--color-division)" size={6} radius="xl" aria-label="Exportes de hoy" />
        </div>

        <Datos filas={[
          ['Alertas', op.activa ? `cada ${op.periodicidadMinutos} min · próximo ${hora(op.proximoReporte)}` : 'apagadas'],
          ['Último reporte', ultimo
            ? <Group gap={6}><InsigniaEstado estado={ultimo.estado} /><Text size="sm">{fechaHora(ultimo.inicio)} · {ultimo.alertas} alerta(s)</Text></Group>
            : 'sin reportes todavía'],
          ['Skills', op.skillsSeleccionadas.length ? op.skillsSeleccionadas.join(', ') : 'todas'],
          ['Perfil', op.perfilActivo ?? '—'],
        ]} />

        {ultimo?.estado === 'ERROR' && ultimo.motivoError && <Text size="sm" c="red">{ultimo.motivoError}</Text>}
        {pendientes.length > 0 && (
          <ul className="pendientes" aria-label="Pendiente para las alertas">{pendientes.map((p) => <li key={p}>{p}</li>)}</ul>
        )}

        <Group gap="xs" mt="xs">
          <Button component={Link} to={`/operacion/${op.id}`} size="xs" radius="xl">Abrir</Button>
          <Button component={Link} to={`/operacion/${op.id}/exportes`} size="xs" radius="xl" variant="light"
            leftSection={<IconDownload size={14} />}>Exportes</Button>
          <Button size="xs" radius="xl" variant="default" leftSection={<IconPlayerPlay size={14} />}
            loading={generar.isPending} onClick={() => generar.mutate()}>Reporte de alertas</Button>
        </Group>
      </Stack>
    </Card>
  );
}
