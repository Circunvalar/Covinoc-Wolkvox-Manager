import { Select, TextInput } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { api, textoError } from '../api/cliente';
import type { InfoDivisiones } from '../api/tipos';

const AYUDA = 'El valor de la columna VEHICULO que identifica a esta campaña.';

/**
 * Campo "Vehículo": los valores de VEHICULO de la tabla de la división elegida (base analítica,
 * solo lectura). Si la base no está configurada o no responde, se escribe a mano.
 */
export function CampoVehiculo({ division, valor, alCambiar }: {
  division: string | null; valor: string; alCambiar: (v: string) => void;
}) {
  const info = useQuery({
    queryKey: ['divisiones'],
    queryFn: () => api.get<InfoDivisiones>('/divisiones'),
    staleTime: Infinity,
  });
  const baseConfigurada = info.data?.baseConfigurada ?? false;
  const vehiculos = useQuery({
    queryKey: ['divisiones', division, 'vehiculos'],
    queryFn: () => api.get<string[]>(`/divisiones/${division}/vehiculos`),
    enabled: Boolean(division) && baseConfigurada,
    staleTime: 5 * 60 * 1000,
  });

  // Si el valor guardado ya no está en la lista se conserva como opción
  const opciones = vehiculos.data ? (valor && !vehiculos.data.includes(valor) ? [valor, ...vehiculos.data] : vehiculos.data) : [];

  const etiqueta = 'Vehículo (campaña en la base)';
  if (!division) {
    return <TextInput label={etiqueta} description={AYUDA} placeholder="Elige primero la división" value={valor} disabled />;
  }
  if (info.isPending) {
    return <TextInput label={etiqueta} description="Consultando la base…" value={valor} disabled />;
  }
  if (!baseConfigurada) {
    return (
      <TextInput label={etiqueta} maxLength={200} placeholder="Ej. CAMPAÑA NORTE" value={valor}
        description="La base analítica no está configurada (.env): escribe el VEHICULO tal como está en la tabla."
        onChange={(e) => alCambiar(e.currentTarget.value)} />
    );
  }
  if (vehiculos.isError) {
    return (
      <TextInput label={etiqueta} maxLength={200} value={valor}
        description={`No se pudieron leer los vehículos (${textoError(vehiculos.error)}). Escríbelo a mano.`}
        onChange={(e) => alCambiar(e.currentTarget.value)} />
    );
  }
  return (
    <Select
      label={etiqueta}
      data={opciones}
      value={valor || null}
      onChange={(v) => alCambiar(v ?? '')}
      searchable
      disabled={vehiculos.isPending}
      placeholder={vehiculos.isPending ? 'Cargando vehículos…' : opciones.length ? 'Elige un vehículo' : 'La tabla no tiene vehículos'}
      description={vehiculos.data
        ? `${vehiculos.data.length} vehículo(s) en la tabla de ${division}. Solo se leen las personas de este vehículo.`
        : AYUDA}
      nothingFoundMessage="Ningún vehículo coincide"
    />
  );
}
