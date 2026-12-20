import { useState, type FormEvent } from 'react';
import { Badge, Button, Group, Select, Stack, Table, Text, TextInput } from '@mantine/core';
import { IconPlus } from '@tabler/icons-react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, textoError } from '../api/cliente';
import type { Rol, Usuario } from '../api/tipos';
import { aviso } from '../componentes/avisos';
import { confirmar } from '../componentes/confirmar';
import { CajaError, Cargando } from '../componentes/Mensajes';
import { Encabezado, Seccion } from '../componentes/Pagina';
import { Tabla } from '../componentes/Tabla';
import { generarClave } from '../lib/clave';
import { fechaHora } from '../lib/formato';

const ROLES: Record<Rol, string> = { ADMIN: 'Administrador', OPERADOR: 'Analista' };

/** Usuarios del inicio de sesión local (solo administradores). El maestro viene del .env. */
export function Usuarios() {
  const consulta = useQuery({ queryKey: ['usuarios'], queryFn: () => api.get<Usuario[]>('/usuarios') });
  return (
    <Stack gap="lg">
      <Encabezado titulo="Usuarios"
        descripcion="Quiénes pueden entrar a la aplicación. Se guardan en un archivo del servidor con la clave cifrada." />
      <Seccion>
        {consulta.isPending ? <Cargando /> : consulta.isError ? <CajaError error={consulta.error} /> : <TablaUsuarios lista={consulta.data} />}
      </Seccion>
      <NuevoUsuario />
    </Stack>
  );
}

function TablaUsuarios({ lista }: { lista: Usuario[] }) {
  return (
    <Tabla columnas={['Usuario', 'Nombre', 'Rol', 'Estado', 'Último ingreso', 'Creado por', '']} anchoMinimo={900}>
      {lista.map((u) => (
        <Table.Tr key={u.usuario}>
          <Table.Td className="mono">{u.usuario}</Table.Td>
          <Table.Td>{u.nombre}</Table.Td>
          <Table.Td>{u.maestro ? 'Maestro (.env)' : ROLES[u.rol]}</Table.Td>
          <Table.Td>
            {!u.activo ? <Badge color="red" variant="light">Inactivo</Badge>
              : u.debeCambiarClave ? <Badge color="yellow" variant="light">Debe cambiar la clave</Badge>
                : <Badge color="teal" variant="light">Activo</Badge>}
          </Table.Td>
          <Table.Td>{u.ultimoIngreso ? fechaHora(u.ultimoIngreso) : '—'}</Table.Td>
          <Table.Td c="dimmed">{u.creadoPor || '—'}</Table.Td>
          <Table.Td>{u.maestro ? <Text size="xs" c="dimmed">Se cambia en el .env</Text> : <Acciones u={u} />}</Table.Td>
        </Table.Tr>
      ))}
    </Tabla>
  );
}

function Acciones({ u }: { u: Usuario }) {
  const cliente = useQueryClient();
  const [ocupado, setOcupado] = useState<string | null>(null);
  const ruta = `/usuarios/${encodeURIComponent(u.usuario)}`;
  const ejecutar = async (clave: string, fn: () => Promise<unknown>, exito: string) => {
    setOcupado(clave);
    try {
      await fn();
      aviso(exito, 'exito');
      await cliente.invalidateQueries({ queryKey: ['usuarios'] });
    } catch (e) {
      aviso(textoError(e), 'error');
    } finally {
      setOcupado(null);
    }
  };
  return (
    <Group gap={6} wrap="nowrap">
      <Button size="compact-xs" variant="default" loading={ocupado === 'activo'}
        onClick={() => ejecutar('activo', () => api.put(ruta, { activo: !u.activo }), u.activo ? 'Usuario desactivado.' : 'Usuario activado.')}>
        {u.activo ? 'Desactivar' : 'Activar'}
      </Button>
      <Button size="compact-xs" variant="default" loading={ocupado === 'rol'}
        onClick={() => ejecutar('rol', () => api.put(ruta, { rol: u.rol === 'ADMIN' ? 'OPERADOR' : 'ADMIN' }), 'Rol cambiado.')}>
        {u.rol === 'ADMIN' ? 'Hacer analista' : 'Hacer administrador'}
      </Button>
      <Button size="compact-xs" variant="default" loading={ocupado === 'clave'} onClick={async () => {
        const temporal = generarClave();
        if (!await confirmar('Poner clave temporal', `La nueva clave temporal de ${u.usuario} será: ${temporal} — cópiala y entrégasela; `
          + 'deberá cambiarla al entrar. Sus sesiones abiertas se cerrarán.', { textoBoton: 'Poner clave' })) return;
        ejecutar('clave', () => api.post(`${ruta}/clave`, { clave: temporal }), 'Clave temporal puesta.');
      }}>Clave temporal</Button>
      <Button size="compact-xs" color="red" variant="light" loading={ocupado === 'eliminar'} onClick={async () => {
        if (!await confirmar('Eliminar usuario', `Se eliminará el usuario ${u.usuario}.`, { textoBoton: 'Eliminar', peligro: true })) return;
        ejecutar('eliminar', () => api.eliminar(ruta), 'Usuario eliminado.');
      }}>Eliminar</Button>
    </Group>
  );
}

function NuevoUsuario() {
  const cliente = useQueryClient();
  const [usuario, setUsuario] = useState('');
  const [nombre, setNombre] = useState('');
  const [rol, setRol] = useState<Rol>('OPERADOR');
  const [clave, setClave] = useState(generarClave);
  const [error, setError] = useState<unknown>(null);
  const [guardando, setGuardando] = useState(false);

  const crear = async (e: FormEvent) => {
    e.preventDefault();
    setGuardando(true);
    setError(null);
    try {
      await api.post('/usuarios', { usuario, nombre, rol, clave });
      aviso(`Usuario ${usuario} creado. Clave temporal: ${clave}`, 'exito');
      setUsuario('');
      setNombre('');
      setClave(generarClave());
      await cliente.invalidateQueries({ queryKey: ['usuarios'] });
    } catch (err) {
      setError(err);
    } finally {
      setGuardando(false);
    }
  };

  return (
    <Seccion titulo="Nuevo usuario">
      <form onSubmit={crear}>
        <Stack>
          <div className="grilla-campos">
            <TextInput label="Usuario" description="Letras sin tildes, números, punto, guion o @." placeholder="ej. ana.gomez"
              maxLength={60} autoComplete="off" autoCapitalize="none" value={usuario} onChange={(e) => setUsuario(e.currentTarget.value)} />
            <TextInput label="Nombre" maxLength={100} autoComplete="off" value={nombre} onChange={(e) => setNombre(e.currentTarget.value)} />
            <Select label="Rol" description="Los administradores también pueden crear usuarios." allowDeselect={false}
              data={Object.entries(ROLES).map(([value, label]) => ({ value, label }))} value={rol} onChange={(v) => v && setRol(v as Rol)} />
            <TextInput label="Clave temporal" description="Entrégasela a la persona: deberá cambiarla al entrar." maxLength={200}
              autoComplete="off" value={clave} onChange={(e) => setClave(e.currentTarget.value)} />
          </div>
          {error !== null && <CajaError error={error} />}
          <Group><Button type="submit" loading={guardando} leftSection={<IconPlus size={16} />}>Crear usuario</Button></Group>
        </Stack>
      </form>
    </Seccion>
  );
}
