import { useState, type FormEvent } from 'react';
import { Button, Card, PasswordInput, Stack, Title } from '@mantine/core';
import { useQueryClient } from '@tanstack/react-query';
import { useNavigate } from 'react-router';
import { api } from '../api/cliente';
import { aviso } from '../componentes/avisos';
import { CajaError, Mensaje } from '../componentes/Mensajes';

/** Cambiar la clave propia (obligatorio la primera vez que se entra con una clave temporal). */
export function CambiarClave({ obligatorio = false }: { obligatorio?: boolean }) {
  const cliente = useQueryClient();
  const navegar = useNavigate();
  const [actual, setActual] = useState('');
  const [nueva, setNueva] = useState('');
  const [repetir, setRepetir] = useState('');
  const [error, setError] = useState<unknown>(null);
  const [guardando, setGuardando] = useState(false);

  const enviar = async (e: FormEvent) => {
    e.preventDefault();
    setError(null);
    if (nueva !== repetir) {
      setError(new Error('Las claves nuevas no coinciden.'));
      return;
    }
    setGuardando(true);
    try {
      await api.post('/acceso/clave', { actual, nueva });
      aviso('Clave cambiada.', 'exito');
      await cliente.invalidateQueries({ queryKey: ['sesion'] });
      if (!obligatorio) navegar('/');
    } catch (err) {
      setError(err);
    } finally {
      setGuardando(false);
    }
  };

  return (
    <Card withBorder padding="lg" maw={460} mx="auto" mt="lg">
      <form onSubmit={enviar}>
        <Stack>
          <Title order={2}>Cambiar mi clave</Title>
          {obligatorio && <Mensaje tipo="aviso" titulo="Entraste con una clave temporal. Para continuar, elige tu propia clave." />}
          <PasswordInput label="Clave actual" autoComplete="current-password" maxLength={200} data-autofocus
            value={actual} onChange={(e) => setActual(e.currentTarget.value)} />
          <PasswordInput label="Clave nueva" description="Mínimo 8 caracteres, con letras y números." autoComplete="new-password"
            maxLength={200} value={nueva} onChange={(e) => setNueva(e.currentTarget.value)} />
          <PasswordInput label="Repite la clave nueva" autoComplete="new-password" maxLength={200}
            value={repetir} onChange={(e) => setRepetir(e.currentTarget.value)} />
          {error !== null && <CajaError error={error} />}
          <Button type="submit" loading={guardando}>Cambiar clave</Button>
        </Stack>
      </form>
    </Card>
  );
}
