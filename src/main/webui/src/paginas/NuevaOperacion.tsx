import { useState, type FormEvent } from 'react';
import { Anchor, Button, Card, Checkbox, Divider, Group, PasswordInput, Stack, Text, TextInput } from '@mantine/core';
import { useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router';
import { api } from '../api/cliente';
import type { Operacion } from '../api/tipos';
import { aviso } from '../componentes/avisos';
import { CampoVehiculo } from '../componentes/CampoVehiculo';
import { ProbarConexion, SelectorDivision, SelectorPeriodicidad } from '../componentes/Campos';
import { CajaError } from '../componentes/Mensajes';
import { Encabezado } from '../componentes/Pagina';

export function NuevaOperacion() {
  const navegar = useNavigate();
  const cliente = useQueryClient();
  const [division, setDivision] = useState<string | null>(null);
  const [vehiculo, setVehiculo] = useState('');
  const [nombre, setNombre] = useState('');
  const [servidor, setServidor] = useState('');
  const [token, setToken] = useState('');
  const [webhook, setWebhook] = useState('');
  const [enviarTeams, setEnviarTeams] = useState(true);
  const [periodicidad, setPeriodicidad] = useState(15);
  const [guardando, setGuardando] = useState(false);
  const [error, setError] = useState<unknown>(null);

  const crear = async (e: FormEvent) => {
    e.preventDefault();
    setGuardando(true);
    setError(null);
    try {
      const op = await api.post<Operacion>('/operaciones', {
        nombre, division: division ?? '', vehiculo, servidorWolkvox: servidor, token, webhookTeams: webhook,
        periodicidadMinutos: periodicidad, activa: false, enviarTeams, incluirTodosLosAgentes: true,
      });
      await cliente.invalidateQueries({ queryKey: ['operaciones'] });
      aviso(`Operación "${op.nombre}" creada. Ahora agrega sus campañas.`, 'exito');
      navegar(`/operacion/${op.id}/campanas`);
    } catch (err) {
      setError(err);
      setGuardando(false);
    }
  };

  return (
    <Stack gap="lg" maw={860}>
      <Encabezado titulo="Nueva operación"
        descripcion="Una operación es un servidor y un token de Wolkvox. Después le agregas sus campañas, configuras los exportes y las alertas." />
      <Card withBorder padding="lg">
        <form onSubmit={crear} noValidate>
          <Stack>
            <div className="grilla-campos">
              <SelectorDivision valor={division} alCambiar={setDivision} />
              <CampoVehiculo division={division} valor={vehiculo} alCambiar={setVehiculo} />
            </div>
            <div className="grilla-campos">
              <TextInput label="Nombre de la operación" description="Así aparecerá en la página y en las alertas de Teams."
                placeholder="Ej. Servicio al cliente" maxLength={100} required autoComplete="off"
                value={nombre} onChange={(e) => setNombre(e.currentTarget.value)} />
              <TextInput label="Servidor de Wolkvox" description="El número de tu operación: https://wv{servidor}.wolkvox.com"
                placeholder="Ej. 0042" maxLength={20} required autoComplete="off"
                value={servidor} onChange={(e) => setServidor(e.currentTarget.value)} />
            </div>
            <PasswordInput label="Token de la API de Wolkvox" required maxLength={1000} autoComplete="new-password"
              description="Se guarda cifrado. Después solo se mostrarán sus últimos 4 caracteres."
              value={token} onChange={(e) => setToken(e.currentTarget.value)} />
            <ProbarConexion ruta="/operaciones/probar-conexion" servidor={servidor} token={token} />

            <Divider label="Alertas a Teams (se puede dejar para después)" labelPosition="left" />
            <PasswordInput label="Enlace de Teams (webhook)" maxLength={2000} autoComplete="off" placeholder="https://...logic.azure.com/..."
              description='En el canal de Teams: … > Workflows > "Post to a channel when a webhook request is received". Se guarda cifrado.'
              value={webhook} onChange={(e) => setWebhook(e.currentTarget.value)} />
            <Checkbox label="Enviar alertas a Teams" description="Se etiqueta a los coordinadores de la planta activa."
              checked={enviarTeams} onChange={(e) => setEnviarTeams(e.currentTarget.checked)} />
            <SelectorPeriodicidad valor={periodicidad} alCambiar={setPeriodicidad} />
            <Text size="sm" c="dimmed">
              Las alertas se crean apagadas y con reglas de ejemplo. Después cargas la planta activa, revisas las reglas y las activas.
            </Text>
            {error !== null && <CajaError error={error} />}
            <Group>
              <Button type="submit" loading={guardando}>Crear operación</Button>
              <Anchor component={Link} to="/" size="sm">Cancelar</Anchor>
            </Group>
          </Stack>
        </form>
      </Card>
    </Stack>
  );
}
