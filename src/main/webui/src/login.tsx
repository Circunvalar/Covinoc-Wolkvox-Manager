import '@fontsource-variable/public-sans';
import '@mantine/core/styles.css';
import 'virtual:variables-tema.css';
import './estilos/app.css';
import { StrictMode, useEffect, useState, type FormEvent } from 'react';
import { createRoot } from 'react-dom/client';
import { Button, Center, MantineProvider, PasswordInput, Stack, Text, TextInput, Title } from '@mantine/core';
import { Mensaje } from './componentes/Mensajes';
import { tema } from './tema';

// Página de inicio de sesión. No usa api/cliente porque ese recarga la página con un 401.
async function llamar<T>(metodo: string, ruta: string, cuerpo?: unknown): Promise<T> {
  const r = await fetch('/api/acceso' + ruta, {
    method: metodo,
    headers: { 'X-Requested-With': 'XMLHttpRequest', 'Content-Type': 'application/json', Accept: 'application/json' },
    body: cuerpo ? JSON.stringify(cuerpo) : undefined,
  });
  let datos: (T & { mensaje?: string }) | null = null;
  try {
    datos = await r.json();
  } catch {
    /* sin cuerpo */
  }
  if (!r.ok) throw new Error(datos?.mensaje || `Error ${r.status}`);
  return datos as T;
}

function InicioSesion() {
  const [usuario, setUsuario] = useState('');
  const [clave, setClave] = useState('');
  const [mensaje, setMensaje] = useState('');
  const [entrando, setEntrando] = useState(false);

  useEffect(() => {
    llamar<{ activo: boolean; maestroConfigurado: boolean }>('GET', '/estado').then((estado) => {
      if (!estado.activo) location.replace('/');
      else if (!estado.maestroConfigurado) {
        setMensaje('Falta configurar el usuario maestro: agrega ALERTAS_ADMIN_USUARIO y ALERTAS_ADMIN_CLAVE al archivo .env y reinicia la aplicación.');
      }
    }).catch(() => { /* se muestra el formulario igual */ });
  }, []);

  const entrar = async (e: FormEvent) => {
    e.preventDefault();
    if (!usuario.trim() || !clave) {
      setMensaje('Escribe tu usuario y tu clave.');
      return;
    }
    setEntrando(true);
    setMensaje('');
    try {
      await llamar('POST', '/entrar', { usuario: usuario.trim(), clave });
      location.replace('/');
    } catch (err) {
      setMensaje(err instanceof Error ? err.message : String(err));
      setEntrando(false);
    }
  };

  return (
    <div className="entrada">
      <section className="entrada-lado" aria-hidden="true">
        <img src="/img/icono.svg" alt="" width={44} height={44} />
        <p className="entrada-lema">Exportes de campañas y alertas de Wolkvox para el equipo de Workforce.</p>
      </section>
      <Center p="xl">
        <form onSubmit={entrar} noValidate className="entrada-formulario">
          <Stack gap="lg">
            <Stack gap={4}>
              <Title order={1} fz="h2">Covinoc Wolkvox Manager</Title>
              <Text c="dimmed" size="sm">Entra con el usuario que te dio el administrador.</Text>
            </Stack>
            <TextInput label="Usuario" size="md" autoComplete="username" autoCapitalize="none" maxLength={60} required data-autofocus autoFocus
              value={usuario} onChange={(e) => setUsuario(e.currentTarget.value)} />
            <PasswordInput label="Clave" size="md" autoComplete="current-password" maxLength={200} required
              value={clave} onChange={(e) => setClave(e.currentTarget.value)} />
            {mensaje && <Mensaje tipo="error" titulo={mensaje} />}
            <Button type="submit" size="md" radius="xl" loading={entrando}>Entrar</Button>
            <Text size="sm" c="dimmed">Si no tienes usuario, pídeselo al administrador de la aplicación.</Text>
          </Stack>
        </form>
      </Center>
    </div>
  );
}

createRoot(document.getElementById('raiz')!).render(
  <StrictMode>
    <MantineProvider theme={tema} defaultColorScheme="auto" withCssVariables={false} withGlobalClasses={false}>
      <InicioSesion />
    </MantineProvider>
  </StrictMode>,
);
