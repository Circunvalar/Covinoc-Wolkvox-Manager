import { useState, type ChangeEvent, type FormEvent } from 'react';
import { Button, FileInput, Group, Radio, Stack, Table, Text, TextInput } from '@mantine/core';
import { IconDatabase, IconDownload, IconUpload } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError, urlDescarga } from '../../../api/cliente';
import type { EstadoPlanta, FilaPlanta, OrigenPlanta, PruebaBaseDatos } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { CajaError, Cargando, Mensaje } from '../../../componentes/Mensajes';
import { Datos, Seccion } from '../../../componentes/Pagina';
import { Tabla } from '../../../componentes/Tabla';
import { fechaHora } from '../../../lib/formato';
import { useOperacion, useRecargarOperacion } from '../contexto';

/** Planta activa: de dónde salen los agentes (base de datos o archivo), con su coordinador y skills. */
export function Planta() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'planta'],
    queryFn: () => api.get<EstadoPlanta>(`/operaciones/${op.id}/planta`),
  });
  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) return <CajaError error={consulta.error} />;
  const estado = consulta.data;
  const deArchivo = estado.origen !== 'BASE_DATOS';
  return (
    <>
      <Origen estado={estado} />
      {deArchivo && <ResumenArchivo estado={estado} />}
      {deArchivo && <SubirArchivo key={estado.cargadoEn ?? 'vacia'} estado={estado} />}
      {deArchivo && estado.muestra.length > 0 && (
        <Seccion titulo={estado.agentes > estado.muestra.length ? `Primeros ${estado.muestra.length} de ${estado.agentes} agentes` : 'Agentes cargados'}>
          <TablaPlanta filas={estado.muestra} />
        </Seccion>
      )}
    </>
  );
}

function TablaPlanta({ filas, titulos = ['ID agente', 'Agente', 'Skills', 'Coordinador', 'Correo'] }: { filas: FilaPlanta[]; titulos?: string[] }) {
  return (
    <Tabla columnas={titulos} anchoMinimo={760}>
      {filas.map((f, i) => (
        <Table.Tr key={`${f.idAgente}-${i}`}>
          <Table.Td className="mono">{f.idAgente}</Table.Td>
          <Table.Td>{f.nombreAgente || ''}</Table.Td>
          <Table.Td>{f.skills || <Text span c="dimmed">—</Text>}</Table.Td>
          <Table.Td>{f.coordinador}</Table.Td>
          <Table.Td>{f.correoCoordinador || <Text span c="dimmed" size="sm">sin correo</Text>}</Table.Td>
        </Table.Tr>
      ))}
    </Tabla>
  );
}

/** Interruptor entre la base de datos de la división (solo lectura) y el archivo Excel. */
function Origen({ estado }: { estado: EstadoPlanta }) {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const [prueba, setPrueba] = useState<{ cargando: boolean; r?: PruebaBaseDatos; error?: unknown }>({ cargando: false });
  const bd = estado.baseDatos;

  const cambiar = async (origen: OrigenPlanta) => {
    try {
      await api.put(`/operaciones/${op.id}/planta/origen`, { origen });
      aviso(origen === 'BASE_DATOS' ? 'La planta activa se leerá de la base de datos.' : 'La planta activa se toma del archivo.', 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
    }
    await recargar(op.id);
  };

  const probar = async () => {
    setPrueba({ cargando: true });
    try {
      setPrueba({ cargando: false, r: await api.post<PruebaBaseDatos>(`/operaciones/${op.id}/planta/probar-base-datos`) });
    } catch (error) {
      setPrueba({ cargando: false, error });
    }
  };

  const ayudaBase = bd.configurada
    ? (op.division && op.vehiculo
      ? `Se lee en cada reporte (solo lectura) con las personas del vehículo "${op.vehiculo}".`
        + (op.division === 'ASSET' ? ' La extensión sale de la columna EXTENSIÓN WOLKVOX.' : ' La extensión se busca en Wolkvox por el DOCUMENTO.')
      : 'Elige la división y el vehículo en "Datos de la operación".')
    : `Pendiente: falta configurar en el .env ${bd.faltantes.join(', ')}.`;

  return (
    <Seccion titulo="De dónde sale la planta activa"
      descripcion="Solo se notifica en Teams a las personas que están en la planta activa. Los correos de los coordinadores se ponen en Configuración > Coordinadores.">
      <Radio.Group value={estado.origen} onChange={(v) => cambiar(v as OrigenPlanta)}>
        <Stack gap="sm">
          <Radio value="BASE_DATOS" label={`Base de datos de la división${op.division ? ' ' + op.division : ''}`} description={ayudaBase}
            disabled={!bd.configurada && estado.origen !== 'BASE_DATOS'} />
          <Radio value="ARCHIVO" label="Archivo Excel (respaldo)" description="Se sube aquí y queda guardado." />
        </Stack>
      </Radio.Group>
      {bd.configurada && (
        <Group><Button variant="default" leftSection={<IconDatabase size={16} />} loading={prueba.cargando} onClick={probar}>Probar la base de datos</Button></Group>
      )}
      {prueba.r && <Mensaje tipo={prueba.r.exito ? 'exito' : 'error'} titulo={prueba.r.mensaje} />}
      {prueba.r && prueba.r.muestra.length > 0 && (
        <TablaPlanta filas={prueba.r.muestra} titulos={['Extensión Wolkvox', 'Agente', 'Skills', 'Coordinador', 'Correo']} />
      )}
      {prueba.error !== undefined && <CajaError error={prueba.error} />}
    </Seccion>
  );
}

function ResumenArchivo({ estado }: { estado: EstadoPlanta }) {
  const op = useOperacion();
  if (!estado.agentes) {
    return <Mensaje tipo="aviso" titulo="Esta operación todavía no tiene planta activa. Sin ella, las alertas salen sin coordinador y no se etiqueta a nadie." />;
  }
  return (
    <Seccion titulo="Planta activa actual"
      acciones={<Button component="a" variant="default" size="xs" leftSection={<IconDownload size={14} />}
        href={urlDescarga(`/operaciones/${op.id}/planta/excel`)}>Descargar planta activa</Button>}>
      <Datos filas={[
        ['Archivo', estado.archivo || '—'],
        ['Cargado', fechaHora(estado.cargadoEn)],
        ['Agentes', String(estado.agentes)],
        ['Coordinadores', String(estado.coordinadores)],
        ['Con skills', `${estado.agentesConSkills} agente(s)`],
      ]} />
      {estado.advertencias.length > 0 && <Mensaje tipo="aviso" titulo="Avisos de la última carga:" lista={estado.advertencias} />}
    </Seccion>
  );
}

function SubirArchivo({ estado }: { estado: EstadoPlanta }) {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const cliente = useQueryClient();
  const [archivo, setArchivo] = useState<File | null>(null);
  const [columnas, setColumnas] = useState(estado.columnas);
  const [hoja, setHoja] = useState(estado.hoja ?? '');
  const [subiendo, setSubiendo] = useState(false);
  const [error, setError] = useState<unknown>(null);
  const columna = (clave: keyof typeof columnas) => ({
    value: columnas[clave],
    maxLength: 100,
    onChange: (e: ChangeEvent<HTMLInputElement>) => { const v = e.currentTarget.value; setColumnas((c) => ({ ...c, [clave]: v })); },
  });

  const subir = async (e: FormEvent) => {
    e.preventDefault();
    if (!archivo) {
      setError(new Error('Elige el archivo Excel de la planta activa.'));
      return;
    }
    const datos = new FormData();
    datos.append('archivo', archivo);
    datos.append('columnaId', columnas.idAgente);
    datos.append('columnaNombre', columnas.nombreAgente);
    datos.append('columnaCoordinador', columnas.coordinador);
    datos.append('columnaCorreo', columnas.correoCoordinador);
    datos.append('columnaSkills', columnas.skills);
    datos.append('hoja', hoja);
    setSubiendo(true);
    setError(null);
    try {
      await api.subir(`/operaciones/${op.id}/planta`, datos);
      aviso('Planta activa cargada.', 'exito');
      await Promise.all([recargar(op.id), cliente.invalidateQueries({ queryKey: ['operacion', op.id, 'planta'] })]);
    } catch (err) {
      setError(err);
      setSubiendo(false);
    }
  };

  return (
    <Seccion titulo={estado.agentes ? 'Reemplazar la planta activa' : 'Subir la planta activa'}
      descripcion="Un Excel con una fila por agente, su coordinador y sus skills. Si tu archivo usa otros nombres de columna, escríbelos aquí: no hace falta cambiar tu Excel.">
      <form onSubmit={subir}>
        <Stack>
          <FileInput label="Archivo Excel" accept=".xlsx,.xls" placeholder="Elegir archivo…" clearable value={archivo} onChange={setArchivo} />
          <div className="grilla-campos">
            <TextInput label="Columna del ID del agente" description="Obligatoria. Debe ser el mismo ID de Wolkvox." {...columna('idAgente')} />
            <TextInput label="Columna del nombre del agente" description="Opcional. Se usa si el ID no coincide." {...columna('nombreAgente')} />
            <TextInput label="Columna del coordinador" description="Obligatoria." {...columna('coordinador')} />
            <TextInput label="Columna del correo del coordinador" description="Necesaria para etiquetarlo (correo de Microsoft 365)." {...columna('correoCoordinador')} />
            <TextInput label="Columna de skills" description="Opcional. Skills separadas por coma; si no está, se toman de Wolkvox." {...columna('skills')} />
            <TextInput label="Hoja" placeholder="Vacío = la primera hoja" maxLength={100} value={hoja} onChange={(e) => setHoja(e.currentTarget.value)} />
          </div>
          {error !== null && <CajaError error={error} />}
          <Group>
            <Button type="submit" leftSection={<IconUpload size={16} />} loading={subiendo}>Subir planta activa</Button>
            <Button component="a" variant="default" leftSection={<IconDownload size={16} />} href={urlDescarga('/planta/plantilla')}>Plantilla vacía</Button>
          </Group>
        </Stack>
      </form>
    </Seccion>
  );
}
