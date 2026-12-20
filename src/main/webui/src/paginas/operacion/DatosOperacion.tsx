import { useState, type FormEvent } from 'react';
import { Button, Group, PasswordInput, Stack, Text, TextInput } from '@mantine/core';
import { IconTrash } from '@tabler/icons-react';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { api, textoError } from '../../api/cliente';
import { aviso } from '../../componentes/avisos';
import { CampoVehiculo } from '../../componentes/CampoVehiculo';
import { ProbarConexion, SelectorDivision } from '../../componentes/Campos';
import { confirmar } from '../../componentes/confirmar';
import { CajaError, Mensaje } from '../../componentes/Mensajes';
import { Seccion } from '../../componentes/Pagina';
import { fechaHora } from '../../lib/formato';
import { datosActuales, useOperacion, useRecargarOperacion } from './contexto';

/** Datos de la operación: nombre, división, vehículo, servidor y token de Wolkvox. */
export function DatosOperacion() {
  const op = useOperacion();
  // Al guardar cambia la versión: el formulario se vuelve a armar con los datos nuevos
  return <Formulario key={op.version} />;
}

function Formulario() {
  const op = useOperacion();
  const recargar = useRecargarOperacion();
  const navegar = useNavigate();
  const cliente = useQueryClient();
  const [nombre, setNombre] = useState(op.nombre);
  const [division, setDivision] = useState<string | null>(op.division);
  const [vehiculo, setVehiculo] = useState(op.vehiculo ?? '');
  const [servidor, setServidor] = useState(op.servidorWolkvox);
  const [token, setToken] = useState('');
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const guardar = async (e: FormEvent) => {
    e.preventDefault();
    setGuardando(true);
    setError(null);
    try {
      await api.put(`/operaciones/${op.id}`, {
        ...datosActuales(op), nombre, division: division ?? '', vehiculo, servidorWolkvox: servidor, token,
      });
      aviso('Cambios guardados.', 'exito');
      await recargar(op.id);
    } catch (err) {
      setError(err);
      setGuardando(false);
    }
  };

  const eliminar = async () => {
    if (!await confirmar('Eliminar operación',
      'Se borran sus campañas, el historial de exportes, sus reglas, su planta activa, su tarjeta y todo su historial de reportes. No se puede deshacer.',
      { textoBoton: 'Eliminar', peligro: true, escribir: op.nombre })) return;
    try {
      await api.eliminar(`/operaciones/${op.id}`);
      aviso('Operación eliminada.', 'exito');
      navegar('/');
      cliente.removeQueries({ queryKey: ['operacion', op.id] });
      await cliente.invalidateQueries({ queryKey: ['operaciones'] });
    } catch (e) {
      aviso(textoError(e), 'error');
    }
  };

  return (
    <>
      <Seccion titulo="Datos de la operación">
        <form onSubmit={guardar} noValidate>
          <Stack>
            {!op.division && <Mensaje tipo="aviso" titulo="Esta operación no tiene división. Elígela para saber de qué base sale su planta activa." />}
            <div className="grilla-campos">
              <SelectorDivision valor={division} alCambiar={setDivision} />
              <CampoVehiculo division={division} valor={vehiculo} alCambiar={setVehiculo} />
            </div>
            <TextInput label="Nombre" maxLength={100} value={nombre} onChange={(e) => setNombre(e.currentTarget.value)} />
            <div className="grilla-campos">
              <TextInput label="Servidor de Wolkvox" description="El número de https://wv{servidor}.wolkvox.com" maxLength={20}
                value={servidor} onChange={(e) => setServidor(e.currentTarget.value)} />
              <PasswordInput label="Token de la API" description="Se guarda cifrado y nunca se vuelve a mostrar completo."
                placeholder={`Guardado: ${op.tokenOculto}. Escribe uno nuevo solo si quieres cambiarlo.`}
                maxLength={1000} autoComplete="new-password" value={token} onChange={(e) => setToken(e.currentTarget.value)} />
            </div>
            <ProbarConexion ruta={`/operaciones/${op.id}/probar-conexion`} servidor={servidor} token={token} />
            {error !== null && <CajaError error={error} />}
            <Group>
              <Button type="submit" loading={guardando}>Guardar cambios</Button>
              {op.actualizadaPor && <Text size="xs" c="dimmed">Último cambio: {fechaHora(op.actualizadaEn)} por {op.actualizadaPor}</Text>}
            </Group>
          </Stack>
        </form>
      </Seccion>
      <Seccion titulo="Zona de peligro" descripcion="Eliminar la operación borra todos sus datos en esta aplicación. En Wolkvox no cambia nada.">
        <Group><Button color="red" variant="light" leftSection={<IconTrash size={16} />} onClick={eliminar}>Eliminar operación</Button></Group>
      </Seccion>
    </>
  );
}
