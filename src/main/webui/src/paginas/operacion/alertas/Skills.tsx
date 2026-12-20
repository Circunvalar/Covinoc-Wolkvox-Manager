import { useState, type FormEvent } from 'react';
import { Badge, Button, Checkbox, Group, Stack, Table, Text, TextInput } from '@mantine/core';
import { IconRefresh, IconSearch } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../../../api/cliente';
import type { EstadoSkills, ResultadoBusquedaSkill, ResultadoMapeoSkills } from '../../../api/tipos';
import { aviso } from '../../../componentes/avisos';
import { CajaError, Cargando, Mensaje } from '../../../componentes/Mensajes';
import { Seccion } from '../../../componentes/Pagina';
import { Tabla } from '../../../componentes/Tabla';
import { fechaHora } from '../../../lib/formato';
import { useOperacion, useRecargarOperacion } from '../contexto';

/**
 * Skills: el filtro principal de las alertas. Se eligen una o varias y solo se reportan los
 * agentes que las tienen. Salen de la planta activa, de Wolkvox o se escriben a mano.
 */
export function Skills() {
  const op = useOperacion();
  const consulta = useQuery({
    queryKey: ['operacion', op.id, 'skills'],
    queryFn: () => api.get<EstadoSkills>(`/operaciones/${op.id}/skills`),
  });
  if (consulta.isPending) return <Cargando />;
  if (consulta.isError) return <CajaError error={consulta.error} />;
  const estado = consulta.data;
  return (
    <>
      <ListaSkills key={estado.seleccionadas.join('|') + estado.skills.length} estado={estado} />
      <div className="grilla-dos">
        <AgregarSkill />
        <Seccion titulo="Traer las skills desde Wolkvox">
          {estado.consultaPorAgente ? <Mapear />
            : estado.consultaPorSkill
              ? <Text size="sm" c="dimmed">Wolkvox entrega los agentes de cada skill por su número (skill_id). Escribe ese número en
                "Agregar una skill": se consultan sus agentes y queda como filtro. Vuelve a buscarla cuando cambien los agentes de la skill.</Text>
              : <Text size="sm" c="dimmed">La consulta de skills en Wolkvox no está configurada en el servidor. Las skills salen del campo
                "{estado.campoTiempoReal}" del tiempo real o de las que escribas a mano.</Text>}
        </Seccion>
      </div>
    </>
  );
}

/** Después de un cambio, el servidor devuelve el estado nuevo: se guarda sin volver a pedirlo. */
function useActualizarSkills() {
  const op = useOperacion();
  const cliente = useQueryClient();
  const recargar = useRecargarOperacion();
  return async (estado: EstadoSkills) => {
    cliente.setQueryData(['operacion', op.id, 'skills'], estado);
    await recargar(op.id);
  };
}

function ListaSkills({ estado }: { estado: EstadoSkills }) {
  const op = useOperacion();
  const actualizar = useActualizarSkills();
  const [marcadas, setMarcadas] = useState(() => new Set(estado.seleccionadas.map((s) => s.toLowerCase())));
  const [cambiado, setCambiado] = useState(false);
  const [guardando, setGuardando] = useState(false);
  const [quitando, setQuitando] = useState<string | null>(null);

  const alternar = (nombre: string, marcar: boolean) => {
    setMarcadas((m) => {
      const n = new Set(m);
      if (marcar) n.add(nombre.toLowerCase()); else n.delete(nombre.toLowerCase());
      return n;
    });
    setCambiado(true);
  };

  const guardar = async () => {
    setGuardando(true);
    const skills = estado.skills.filter((s) => marcadas.has(s.nombre.toLowerCase())).map((s) => s.nombre);
    try {
      await actualizar(await api.put<EstadoSkills>(`/operaciones/${op.id}/skills/seleccion`, { skills }));
      aviso(skills.length ? `Se reportarán ${skills.length} skill(s).` : 'Sin filtro: se reportan todos los agentes.', 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
      setGuardando(false);
    }
  };

  const quitar = async (skill: string) => {
    setQuitando(skill);
    try {
      await actualizar(await api.post<EstadoSkills>(`/operaciones/${op.id}/skills/quitar`, { skill }));
      aviso(`Skill "${skill}" quitada.`, 'exito');
    } catch (e) {
      aviso(textoError(e), 'error');
      setQuitando(null);
    }
  };

  return (
    <Seccion titulo="Skills que se reportan"
      descripcion="Las alertas solo incluyen a los agentes que tienen alguna de las skills marcadas, y cada alerta dice su skill. Puedes marcar varias. Sin ninguna marcada se reportan todos los agentes.">
      {estado.seleccionadas.length > 0 && (
        <Group gap={6}>{estado.seleccionadas.map((s) => <Badge key={s} variant="light">{s}</Badge>)}</Group>
      )}
      {estado.avisos.length > 0 && <Mensaje tipo="aviso" lista={estado.avisos} />}
      <Text size="sm" c="dimmed">Planta activa: {estado.agentesPlanta} agente(s), {estado.agentesConSkills} con skill conocida.</Text>
      {estado.skills.length === 0
        ? <Text size="sm" c="dimmed">Todavía no hay skills. Agrega la columna "Skills" a la planta activa, consulta Wolkvox o escribe una skill abajo.</Text>
        : (
          <>
            <Tabla columnas={['Reportar', 'Skill', 'Agentes (planta)', 'Agentes (Wolkvox)', 'Agregada por', '']}>
              {estado.skills.map((s) => (
                <Table.Tr key={s.nombre}>
                  <Table.Td>
                    <Checkbox aria-label={`Reportar la skill ${s.nombre}`} checked={marcadas.has(s.nombre.toLowerCase())}
                      onChange={(e) => alternar(s.nombre, e.currentTarget.checked)} />
                  </Table.Td>
                  <Table.Td fw={700}>{s.nombre}</Table.Td>
                  <Table.Td className="numero">{s.agentesPlanta}</Table.Td>
                  <Table.Td className="numero">{s.agentesWolkvox}</Table.Td>
                  <Table.Td><Text size="xs" c="dimmed">{s.registradaPor ? `${s.registradaPor} · ${fechaHora(s.registradaEn)}` : 'De la planta activa'}</Text></Table.Td>
                  <Table.Td>
                    {s.registrada && (
                      <Button size="compact-xs" variant="subtle" color="red" loading={quitando === s.nombre} onClick={() => quitar(s.nombre)}>Quitar</Button>
                    )}
                  </Table.Td>
                </Table.Tr>
              ))}
            </Tabla>
            <Group><Button disabled={!cambiado} loading={guardando} onClick={guardar}>Guardar selección</Button></Group>
          </>
        )}
    </Seccion>
  );
}

function AgregarSkill() {
  const op = useOperacion();
  const actualizar = useActualizarSkills();
  const [skill, setSkill] = useState('');
  const [buscando, setBuscando] = useState(false);
  const [avisos, setAvisos] = useState<{ lista: string[]; guardarIgual: boolean } | null>(null);
  const [error, setError] = useState<unknown>(null);

  const enviar = async (forzar: boolean) => {
    const valor = skill.trim();
    if (!valor) {
      setError(new Error('Escribe el número de la skill.'));
      return;
    }
    setBuscando(true);
    setError(null);
    try {
      const r = await api.post<ResultadoBusquedaSkill>(`/operaciones/${op.id}/skills/buscar`, { skill: valor, forzar });
      if (r.guardada) {
        setSkill('');
        aviso(r.encontrada
          ? `Skill "${r.skill}" agregada: ${r.agentesPlanta} agente(s) en la planta, ${r.agentesWolkvox} en Wolkvox.`
          : `Skill "${r.skill}" guardada como filtro (todavía sin agentes).`, 'exito');
        setAvisos(r.avisos.length ? { lista: r.avisos, guardarIgual: false } : null);
        await actualizar(r.estado);
      } else {
        setAvisos({ lista: r.avisos, guardarIgual: true });
      }
    } catch (e) {
      setError(e);
    } finally {
      setBuscando(false);
    }
  };

  return (
    <Seccion titulo="Agregar una skill"
      descripcion="Escribe el número de la skill en Wolkvox (skill_id). Se consultan sus agentes; si tiene agentes, queda seleccionada como filtro de las alertas.">
      <form onSubmit={(e: FormEvent) => { e.preventDefault(); enviar(false); }}>
        <Stack>
          <TextInput label="Skill (skill_id)" placeholder="Ej. 12 (el número de la skill en Wolkvox)" maxLength={200} autoComplete="off"
            value={skill} onChange={(e) => setSkill(e.currentTarget.value)} />
          {avisos && (
            <Mensaje tipo="aviso" lista={avisos.lista}>
              {avisos.guardarIgual && <Button size="xs" variant="default" mt="xs" onClick={() => enviar(true)}>Guardarla igual como filtro</Button>}
            </Mensaje>
          )}
          {error !== null && <CajaError error={error} />}
          <Group><Button type="submit" leftSection={<IconSearch size={16} />} loading={buscando}>Buscar y agregar al filtro</Button></Group>
        </Stack>
      </form>
    </Seccion>
  );
}

function Mapear() {
  const op = useOperacion();
  const actualizar = useActualizarSkills();
  const [cargando, setCargando] = useState(false);
  const [resultado, setResultado] = useState<ResultadoMapeoSkills | null>(null);
  const [error, setError] = useState<unknown>(null);
  const mapear = async () => {
    setCargando(true);
    setError(null);
    try {
      const r = await api.post<ResultadoMapeoSkills>(`/operaciones/${op.id}/skills/mapear`);
      setResultado(r);
      await actualizar(r.estado);
    } catch (e) {
      setError(e);
    } finally {
      setCargando(false);
    }
  };
  return (
    <Stack>
      <Text size="sm" c="dimmed">Pregunta a Wolkvox la skill de cada agente de la planta activa y la guarda. Hazlo cuando cambie la planta o las skills de los agentes.</Text>
      <Group><Button variant="default" leftSection={<IconRefresh size={16} />} loading={cargando} onClick={mapear}>Consultar las skills en Wolkvox</Button></Group>
      {cargando && <Text size="xs" c="dimmed">Consultando Wolkvox… (puede tardar unos minutos)</Text>}
      {resultado && (
        <Mensaje tipo={resultado.errores.length ? 'aviso' : 'exito'} lista={resultado.errores}
          titulo={`Se consultaron ${resultado.agentesConsultados} agente(s): ${resultado.agentesConSkills} con skills, ${resultado.skillsEncontradas} skill(s) distintas.`} />
      )}
      {error !== null && <CajaError error={error} />}
    </Stack>
  );
}
