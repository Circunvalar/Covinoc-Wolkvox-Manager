import { Stack } from '@mantine/core';
import { Desconexiones } from './Desconexiones';
import { Envio } from './Envio';
import { Excepciones } from './Excepciones';
import { Perfiles } from './Perfiles';
import { Planta } from './Planta';
import { Reglas } from './Reglas';
import { Reportes } from './Reportes';
import { Skills } from './Skills';
import { Tarjeta } from './Tarjeta';

/** Las cuatro pestañas de Alertas: cada una junta pantallas que antes estaban separadas. */
export function EnvioYTarjeta() {
  return <Stack gap="xl"><Envio /><Tarjeta /></Stack>;
}

export function PlantaYSkills() {
  return <Stack gap="xl"><Planta /><Skills /></Stack>;
}

export function ReglasYPerfiles() {
  return <Stack gap="xl"><Reglas /><Perfiles /></Stack>;
}

/** Lo que pasa hoy: primero lo que pide revisión (desconexiones), luego excepciones y reportes. */
export function Seguimiento() {
  return <Stack gap="xl"><Desconexiones /><Excepciones /><Reportes /></Stack>;
}
