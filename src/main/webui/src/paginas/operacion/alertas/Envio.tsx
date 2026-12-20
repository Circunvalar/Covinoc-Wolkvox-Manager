import { useState, type FormEvent } from 'react';
import { Badge, Button, Checkbox, Group, PasswordInput, Stack, Text } from '@mantine/core';
import { IconPlayerPause, IconPlayerPlay } from '@tabler/icons-react';
import { api, textoError } from '../../../api/cliente';
import { aviso } from '../../../componentes/avisos';
import { SelectorPeriodicidad } from '../../../componentes/Campos';
import { CajaError } from '../../../componentes/Mensajes';
import { Datos, Seccion } from '../../../componentes/Pagina';
import { fechaHora, hora } from '../../../lib/formato';
import { InsigniaEstado } from '../../../componentes/Mensajes';
import { datosActuales, useOperacion, useRecargarOperacion } from '../contexto';

/** Envío de las alertas: encender/apagar, cada cuánto, enlace de Teams y Excel del reporte. */
export function Envio() {
  const op = useOperacion();
  return (
    <>
      <EstadoAutomatico />
      <Formulario key={op.version} />
    </>
  );
}

function EstadoAutomatico() {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const [cambiando, setCambiando] = useState(false);
  const cambiar = async () => {
    setCambiando(true);
    try {
      await api.put(`/operaciones/${op.id}/activa`, { activa: !op.activa });
      aviso(op.activa ? 'Reportes automáticos desactivados.' : 'Reportes automáticos activados.', 'exito');
      await recargar(op.id);
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setCambiando(false);
    }
  };
  const ultimo = op.ultimoReporte;
  return (
    <Seccion
      titulo="Reportes automáticos"
      acciones={op.activa
        ? <Button variant="default" leftSection={<IconPlayerPause size={16} />} loading={cambiando} onClick={cambiar}>Desactivar</Button>
        : <Button leftSection={<IconPlayerPlay size={16} />} loading={cambiando} onClick={cambiar}>Activar reportes automáticos</Button>}
    >
      <Datos filas={[
        ['Estado', op.activa ? <Badge color="teal" variant="light">Activos</Badge> : <Badge color="gray" variant="light">Apagados</Badge>],
        ['Frecuencia', op.activa ? `cada ${op.periodicidadMinutos} min · próximo a las ${hora(op.proximoReporte)}` : `cada ${op.periodicidadMinutos} min (cuando se activen)`],
        ['Último reporte', ultimo ? <Group gap={6}><InsigniaEstado estado={ultimo.estado} /><Text size="sm">{fechaHora(ultimo.inicio)} · {ultimo.alertas} alerta(s)</Text></Group> : 'sin reportes todavía'],
        ['Skills', op.skillsSeleccionadas.length ? op.skillsSeleccionadas.join(', ') : 'todas (sin filtro)'],
        ['Perfil', op.perfilActivo ?? 'ninguno'],
      ]} />
    </Seccion>
  );
}

function Formulario() {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const [webhook, setWebhook] = useState('');
  const [quitarWebhook, setQuitarWebhook] = useState(false);
  const [enviarTeams, setEnviarTeams] = useState(op.enviarTeams);
  const [periodicidad, setPeriodicidad] = useState(op.periodicidadMinutos);
  const [incluirTodos, setIncluirTodos] = useState(op.incluirTodosLosAgentes);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const guardar = async (e: FormEvent) => {
    e.preventDefault();
    setGuardando(true);
    setError(null);
    try {
      await api.put(`/operaciones/${op.id}`, {
        ...datosActuales(op), webhookTeams: webhook, quitarWebhook, enviarTeams,
        periodicidadMinutos: periodicidad, incluirTodosLosAgentes: incluirTodos,
      });
      aviso('Cambios guardados.', 'exito');
      await recargar(op.id);
    } catch (err) {
      setError(err);
      setGuardando(false);
    }
  };

  return (
    <Seccion titulo="Envío a Teams">
      <form onSubmit={guardar} noValidate>
        <Stack>
          <SelectorPeriodicidad valor={periodicidad} alCambiar={setPeriodicidad} />
          <PasswordInput label="Enlace de Teams (webhook)" maxLength={2000} autoComplete="off"
            description='En el canal: … > Workflows > "Post to a channel when a webhook request is received". Se guarda cifrado.'
            placeholder={op.tieneWebhook ? `Guardado (${op.webhookOculto}). Escribe uno nuevo solo para cambiarlo.` : 'https://...logic.azure.com/...'}
            value={webhook} onChange={(e) => setWebhook(e.currentTarget.value)} />
          {op.tieneWebhook && (
            <Checkbox label="Quitar el enlace de Teams guardado" checked={quitarWebhook} onChange={(e) => setQuitarWebhook(e.currentTarget.checked)} />
          )}
          <Checkbox label="Enviar alertas a Teams"
            description="Solo se etiqueta a los coordinadores de las personas que están en la planta activa. Sus correos se ponen en Configuración > Coordinadores."
            checked={enviarTeams} onChange={(e) => setEnviarTeams(e.currentTarget.checked)} />
          <Checkbox label="Incluir en el Excel del reporte una hoja con todos los agentes conectados"
            checked={incluirTodos} onChange={(e) => setIncluirTodos(e.currentTarget.checked)} />
          {error !== null && <CajaError error={error} />}
          <Group><Button type="submit" loading={guardando}>Guardar cambios</Button></Group>
        </Stack>
      </form>
    </Seccion>
  );
}
