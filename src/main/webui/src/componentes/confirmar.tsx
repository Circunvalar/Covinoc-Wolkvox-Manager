import { useState } from 'react';
import { Button, Group, Stack, Text, TextInput } from '@mantine/core';
import { modals } from '@mantine/modals';

interface Opciones {
  textoBoton?: string;
  peligro?: boolean;
  /** Si se da, hay que escribir este texto para poder confirmar (acciones que no se pueden deshacer). */
  escribir?: string;
}

/** Ventana de confirmación. Devuelve true si la persona confirmó. */
export function confirmar(titulo: string, mensaje: string, { textoBoton = 'Confirmar', peligro = false, escribir }: Opciones = {}) {
  return new Promise<boolean>((resolver) => {
    let resuelto = false;
    const terminar = (valor: boolean) => {
      if (resuelto) return;
      resuelto = true;
      resolver(valor);
    };
    if (escribir) {
      const id = modals.open({
        title: titulo,
        onClose: () => terminar(false),
        children: (
          <ConfirmarEscribiendo
            mensaje={mensaje}
            texto={escribir}
            textoBoton={textoBoton}
            alConfirmar={() => { terminar(true); modals.close(id); }}
            alCancelar={() => modals.close(id)}
          />
        ),
      });
      return;
    }
    modals.openConfirmModal({
      title: titulo,
      children: <Text size="sm">{mensaje}</Text>,
      labels: { confirm: textoBoton, cancel: 'Cancelar' },
      confirmProps: peligro ? { color: 'red' } : undefined,
      onConfirm: () => terminar(true),
      onCancel: () => terminar(false),
      onClose: () => terminar(false),
    });
  });
}

function ConfirmarEscribiendo({ mensaje, texto, textoBoton, alConfirmar, alCancelar }: {
  mensaje: string; texto: string; textoBoton: string; alConfirmar: () => void; alCancelar: () => void;
}) {
  const [valor, setValor] = useState('');
  return (
    <Stack>
      <Text size="sm">{mensaje}</Text>
      <TextInput
        label={`Escribe "${texto}" para confirmar`}
        value={valor}
        onChange={(e) => setValor(e.currentTarget.value)}
        autoComplete="off"
        data-autofocus
      />
      <Group justify="flex-end">
        <Button variant="default" onClick={alCancelar}>Cancelar</Button>
        <Button color="red" disabled={valor.trim() !== texto} onClick={alConfirmar}>{textoBoton}</Button>
      </Group>
    </Stack>
  );
}
