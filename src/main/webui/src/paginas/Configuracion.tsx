import { useEffect, useMemo, useState } from 'react';
import { Button, Checkbox, Code, Group, NumberInput, SegmentedControl, Select, Stack, Table, Text, TextInput, Title, useMantineColorScheme, type MantineColorScheme } from '@mantine/core';
import { IconDownload, IconRefresh, IconSearch } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api, textoError, urlDescarga } from '../api/cliente';
import { DIVISIONES, type Coordinador, type Info, type ListaCoordinadores, type ReporteDivision, type TotalReporte, type AjustesBitacora as AjustesBitacoraTipo } from '../api/tipos';
import { aviso } from '../componentes/avisos';
import { CampoRuta } from '../componentes/ExploradorCarpetas';
import { CajaError, Cargando, Mensaje } from '../componentes/Mensajes';
import { Datos, Encabezado, Seccion } from '../componentes/Pagina';
import { Tabla } from '../componentes/Tabla';
import { fechaHora, numero, sumarDias } from '../lib/formato';
import { cerrarSesion, useSesion } from '../sesion';

export function Configuracion() {
  const info = useQuery({ queryKey: ['info'], queryFn: () => api.get<Info>('/info') });
  return (
    <Stack gap="lg">
      <Encabezado titulo="Configuración general" descripcion="Ajustes de la aplicación que no dependen de una operación." />
      <div className="grilla-dos">
        <Apariencia />
        <MiSesion />
        <Seccion titulo="Información">
          {info.data
            ? <Datos filas={[['Versión', info.data.version], ['Zona horaria', info.data.zonaHoraria], ['Hora del servidor', fechaHora(info.data.horaServidor)]]} />
            : <Text size="sm" c="dimmed">{info.isPending ? 'Consultando…' : 'No se pudo consultar la información del servidor.'}</Text>}
          <Text size="sm" c="dimmed">Registros: logs/covinoc-wolkvox-manager.log, logs/errores.log y logs/auditoria.log.</Text>
        </Seccion>
      </div>
      {info.isPending ? null : <ReportesDivision hoy={(info.data?.horaServidor ?? new Date().toISOString()).slice(0, 10)} />}
      <AjustesBitacora />
      <Coordinadores />
    </Stack>
  );
}

function Apariencia() {
  const { colorScheme, setColorScheme } = useMantineColorScheme({ keepTransitions: true });
  return (
    <Seccion titulo="Apariencia" descripcion="Se guarda en este navegador.">
      <SegmentedControl
        value={colorScheme}
        onChange={(v) => { setColorScheme(v as MantineColorScheme); aviso('Apariencia aplicada.', 'exito'); }}
        data={[{ value: 'light', label: 'Claro' }, { value: 'dark', label: 'Oscuro' }, { value: 'auto', label: 'Igual que el equipo' }]}
        aria-label="Modo de color"
      />
    </Seccion>
  );
}

function MiSesion() {
  const { data: s } = useSesion();
  if (!s) return <Seccion titulo="Mi sesión"><Text size="sm" c="dimmed">No se pudo leer la sesión.</Text></Seccion>;
  const puedeSalir = s.loginLocal && Boolean(s.usuario);
  return (
    <Seccion titulo="Mi sesión">
      <Datos filas={[
        ['Nombre', s.nombre || '—'],
        ...(s.usuario ? [['Usuario', s.usuario] as [string, string]] : []),
        ['Rol', s.maestro ? 'Maestro (.env)' : s.esAdmin ? 'Administrador' : 'Analista'],
      ]} />
      <Group gap="xs">
        {puedeSalir && !s.maestro && <Button component={Link} to="/clave" variant="default" size="xs">Cambiar mi clave</Button>}
        {s.loginLocal && s.esAdmin && <Button component={Link} to="/usuarios" variant="default" size="xs">Administrar usuarios</Button>}
        {puedeSalir && <Button color="red" variant="light" size="xs" onClick={cerrarSesion}>Cerrar sesión</Button>}
      </Group>
      {!puedeSalir && <Text size="sm" c="dimmed">Sin inicio de sesión: la aplicación solo se abre desde este equipo.</Text>}
    </Seccion>
  );
}

// ---------------------------------------------------------------------
// Reporte de alertas por división: todas las operaciones de ASSET, ACTIVITY o SEP juntas.
// ---------------------------------------------------------------------
function ReportesDivision({ hoy }: { hoy: string }) {
  const [division, setDivision] = useState<string>(DIVISIONES[0]);
  const [desde, setDesde] = useState(hoy);
  const [hasta, setHasta] = useState(hoy);
  const [pedido, setPedido] = useState<{ division: string; desde: string; hasta: string } | null>(null);
  const consulta = useQuery({
    queryKey: ['reporte-division', pedido],
    queryFn: () => api.get<ReporteDivision>(`/divisiones/${pedido!.division}/reporte?desde=${pedido!.desde}&hasta=${pedido!.hasta}`),
    enabled: pedido !== null,
  });
  const rapido = (dias: number) => {
    const inicio = sumarDias(hoy, -dias);
    setDesde(inicio);
    setHasta(hoy);
    setPedido({ division, desde: inicio, hasta: hoy });
  };

  return (
    <Seccion titulo="Reportes de alertas por división"
      descripcion="Junta las alertas de todas las operaciones de una división. Incluye también a las personas que no se notificaron por no estar en la base.">
      <Group align="flex-end" gap="sm">
        <Select label="División" data={DIVISIONES} value={division} onChange={(v) => v && setDivision(v)} allowDeselect={false} w={160} />
        <TextInput label="Desde" type="date" value={desde} max={hoy} onChange={(e) => setDesde(e.currentTarget.value)} />
        <TextInput label="Hasta" type="date" value={hasta} max={hoy} onChange={(e) => setHasta(e.currentTarget.value)} />
      </Group>
      <Group gap="xs">
        <Button loading={consulta.isFetching} onClick={() => setPedido({ division, desde, hasta })}>Ver reporte</Button>
        <Button component="a" variant="default" leftSection={<IconDownload size={16} />}
          href={urlDescarga(`/divisiones/${division}/reporte/excel?desde=${desde}&hasta=${hasta}`)}>Descargar Excel</Button>
        <Button variant="subtle" size="xs" onClick={() => rapido(0)}>Hoy</Button>
        <Button variant="subtle" size="xs" onClick={() => rapido(6)}>Últimos 7 días</Button>
        <Button variant="subtle" size="xs" onClick={() => rapido(29)}>Últimos 30 días</Button>
      </Group>
      {consulta.isError && <CajaError error={consulta.error} />}
      {consulta.data && <ResultadoDivision r={consulta.data} />}
    </Seccion>
  );
}

function ResultadoDivision({ r }: { r: ReporteDivision }) {
  const rango = r.desde === r.hasta ? r.desde : `${r.desde} a ${r.hasta}`;
  if (!r.alertas) {
    return <Mensaje tipo="info" titulo={`Sin alertas en ${r.division} (${rango}).`}
      lista={r.campanas ? [] : ['Esta división todavía no tiene operaciones configuradas.']} />;
  }
  return (
    <Stack>
      <Datos filas={[['Alertas', numero(r.alertas)], ['Agentes', numero(r.agentes)], ['Operaciones', numero(r.campanas)], ['Rango', rango]]} />
      <div className="grilla-dos">
        <TablaTotales titulo="Por operación" filas={r.porCampana} />
        <TablaTotales titulo="Por coordinador" filas={r.porCoordinador} />
        <TablaTotales titulo="Por estado" filas={r.porEstado} />
        {r.porDia.length > 1 && <TablaTotales titulo="Por día" filas={r.porDia} max={31} />}
      </div>
    </Stack>
  );
}

function TablaTotales({ titulo, filas, max = 15 }: { titulo: string; filas: TotalReporte[]; max?: number }) {
  return (
    <Stack gap={4}>
      <Title order={4}>{titulo}</Title>
      <Tabla columnas={['Nombre', 'Alertas', 'Agentes']} anchoMinimo={300}>
        {filas.slice(0, max).map((f) => (
          <Table.Tr key={f.nombre}>
            <Table.Td>{f.nombre}</Table.Td>
            <Table.Td className="numero">{numero(f.alertas)}</Table.Td>
            <Table.Td className="numero">{numero(f.agentes)}</Table.Td>
          </Table.Tr>
        ))}
      </Tabla>
      {filas.length > max && <Text size="xs" c="dimmed">Se muestran {max} de {filas.length}; el resto está en el Excel.</Text>}
    </Stack>
  );
}

// ---------------------------------------------------------------------
// Coordinadores: salen de las tablas de las 3 divisiones; el correo se pone a mano y queda en
// datos/coordinadores.xlsx (uno por nombre de coordinador).
// ---------------------------------------------------------------------
function Coordinadores() {
  const cliente = useQueryClient();
  const [filtro, setFiltro] = useState('');
  const [soloSinCorreo, setSoloSinCorreo] = useState(false);
  const [releyendo, setReleyendo] = useState(false);
  const consulta = useQuery({ queryKey: ['coordinadores'], queryFn: () => api.get<ListaCoordinadores>('/coordinadores') });

  const releer = async () => {
    setReleyendo(true);
    try {
      cliente.setQueryData(['coordinadores'], await api.get<ListaCoordinadores>('/coordinadores?recargar=true'));
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setReleyendo(false);
    }
  };

  const datos = consulta.data;
  const visibles = useMemo(() => {
    if (!datos) return [];
    const texto = filtro.trim().toLowerCase();
    return datos.coordinadores.filter((c) => (!soloSinCorreo || !c.correo)
      && (!texto || [c.nombre, c.correo, c.division, ...c.vehiculos].join(' ').toLowerCase().includes(texto)));
  }, [datos, filtro, soloSinCorreo]);

  return (
    <Seccion titulo="Coordinadores"
      descripcion="Salen de las tablas de ASSET, ACTIVITY y SEP. El correo es uno por coordinador y se usa para etiquetarlo en Teams. Se guarda en un Excel que también puedes abrir y corregir a mano.">
      <Group gap="sm" align="center">
        <TextInput placeholder="Buscar coordinador, vehículo o correo" leftSection={<IconSearch size={16} />} w={320}
          value={filtro} onChange={(e) => setFiltro(e.currentTarget.value)} aria-label="Buscar coordinador" />
        <Checkbox label="Solo sin correo" checked={soloSinCorreo} onChange={(e) => setSoloSinCorreo(e.currentTarget.checked)} />
        <Button variant="default" leftSection={<IconRefresh size={16} />} loading={releyendo} onClick={releer}>Volver a leer la base</Button>
        <Button component="a" variant="default" leftSection={<IconDownload size={16} />} href={urlDescarga('/coordinadores/excel')}>Descargar Excel</Button>
      </Group>
      {consulta.isPending && <Cargando texto="Leyendo los coordinadores de la base…" />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {datos && (
        <>
          {!datos.baseConfigurada && <Mensaje tipo="aviso" titulo="La base analítica no está configurada en el .env: solo se ven los coordinadores que ya están en el Excel." />}
          {datos.errores.length > 0 && <Mensaje tipo="error" titulo="No se pudieron leer algunas divisiones" lista={datos.errores} />}
          <Text size="sm" c="dimmed">
            {datos.coordinadores.length} coordinador(es) · {datos.sinCorreo} sin correo · archivo: <Code>{datos.archivo}</Code>
          </Text>
          {visibles.length
            ? (
              <Tabla columnas={['Coordinador', 'División', 'Vehículos', 'Personas', 'Correo', '']} anchoMinimo={900}>
                {visibles.map((c) => <FilaCoordinador key={c.nombre} c={c} />)}
              </Tabla>
            )
            : <Text size="sm" c="dimmed">Ningún coordinador coincide con la búsqueda.</Text>}
        </>
      )}
    </Seccion>
  );
}

function FilaCoordinador({ c }: { c: Coordinador }) {
  const cliente = useQueryClient();
  const [correo, setCorreo] = useState(c.correo ?? '');
  const [guardando, setGuardando] = useState(false);
  const cambiado = correo.trim() !== (c.correo ?? '');
  const guardar = async () => {
    setGuardando(true);
    try {
      const nuevo = await api.put<Coordinador>('/coordinadores', { nombre: c.nombre, correo });
      cliente.setQueryData<ListaCoordinadores>(['coordinadores'], (d) => {
        if (!d) return d;
        const coordinadores = d.coordinadores.map((k) => (k.nombre === c.nombre ? { ...k, ...nuevo } : k));
        return { ...d, coordinadores, sinCorreo: coordinadores.filter((k) => k.enBase && !k.correo).length };
      });
      aviso(`Correo de ${c.nombre} guardado.`, 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setGuardando(false);
    }
  };
  return (
    <Table.Tr>
      <Table.Td>{c.nombre}{!c.enBase && <Text span size="xs" c="dimmed"> (ya no está en la base)</Text>}</Table.Td>
      <Table.Td>{c.division || '—'}</Table.Td>
      <Table.Td maw={260}>{c.vehiculos.join(', ') || '—'}</Table.Td>
      <Table.Td className="numero">{c.agentes}</Table.Td>
      <Table.Td miw={240}>
        <TextInput type="email" size="xs" maxLength={200} placeholder="nombre@empresa.com" aria-label={`Correo de ${c.nombre}`}
          value={correo} onChange={(e) => setCorreo(e.currentTarget.value)}
          onKeyDown={(e) => { if (e.key === 'Enter' && cambiado) guardar(); }} />
      </Table.Td>
      <Table.Td><Button size="compact-xs" variant="default" disabled={!cambiado} loading={guardando} onClick={guardar}>Guardar</Button></Table.Td>
    </Table.Tr>
  );
}

/** Rutas de la bitácora y del cierre del día, y la pausa entre envíos a Wolkvox. */
function AjustesBitacora() {
  const cliente = useQueryClient();
  const consulta = useQuery({ queryKey: ['bitacora', 'ajustes'], queryFn: () => api.get<AjustesBitacoraTipo>('/bitacora/ajustes') });
  const [valores, setValores] = useState<AjustesBitacoraTipo | null>(null);
  const [guardando, setGuardando] = useState(false);
  const [errores, setErrores] = useState<string[]>([]);
  useEffect(() => { if (consulta.data) setValores(consulta.data); }, [consulta.data]);
  const v = valores;
  const cambiar = (c: Partial<AjustesBitacoraTipo>) => setValores((x) => (x ? { ...x, ...c } : x));
  const guardar = async () => {
    if (!v) return;
    setGuardando(true);
    setErrores([]);
    try {
      cliente.setQueryData(['bitacora', 'ajustes'], await api.put<AjustesBitacoraTipo>('/bitacora/ajustes', v));
      cliente.invalidateQueries({ queryKey: ['bitacora'] });
      aviso('Ajustes de la bitácora guardados.', 'exito');
    } catch (e) {
      const err = e as { errores?: string[] };
      setErrores(err.errores?.length ? err.errores : [textoError(e)]);
    } finally {
      setGuardando(false);
    }
  };
  return (
    <Seccion titulo="Bitácora y cargue"
      descripcion="Una bitácora para todas las operaciones. La manual solo se lee; la app escribe Bitacora-app.xlsx y Bitacora-consolidada.xlsx en la carpeta de salida (la sincronizada con OneDrive).">
      {consulta.isPending && <Cargando />}
      {consulta.isError && <CajaError error={consulta.error} />}
      {v && (
        <Stack gap="sm">
          <CampoRuta archivo etiqueta="Bitácora manual (solo lectura)" descripcion="El Excel que se edita a mano en SharePoint, sincronizado en este computador."
            valor={v.rutaManual ?? ''} onCambio={(r) => cambiar({ rutaManual: r })} />
          <CampoRuta etiqueta="Carpeta de salida" descripcion="Donde la app deja sus archivos de bitácora."
            valor={v.carpetaSalida ?? ''} onCambio={(r) => cambiar({ carpetaSalida: r })} />
          <CampoRuta etiqueta="Carpeta de exportes del cierre" descripcion="Donde se guardan los exportes del cierre del día en este computador."
            valor={v.carpetaExportes ?? ''} onCambio={(r) => cambiar({ carpetaExportes: r })} />
          <NumberInput label="Pausa entre envíos a Wolkvox (segundos)" description="Entre bloques del cargue y entre remarcaciones. Entre 5 y 300."
            min={5} max={300} w={320} value={v.pausaSegundos} onChange={(n) => cambiar({ pausaSegundos: Number(n) || 0 })} />
          {errores.length > 0 && <Mensaje tipo="error" titulo="No se guardó" lista={errores} />}
          <Group justify="flex-end"><Button loading={guardando} onClick={guardar}>Guardar</Button></Group>
        </Stack>
      )}
    </Seccion>
  );
}
