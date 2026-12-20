import { render, screen } from '@testing-library/react';
import { MantineProvider } from '@mantine/core';
import { MensajeTeams } from '../componentes/VistaTeams';

const tarjeta = {
  type: 'AdaptiveCard',
  body: [
    { type: 'TextBlock', text: '⚠️ Agentes excediendo tiempos', weight: 'Bolder', color: 'Attention', size: 'Medium' },
    { type: 'TextBlock', text: 'Grupo de <at>Ana Gómez</at> con **3** alertas y _avisos_' },
    { type: 'FactSet', facts: [{ title: 'Estado', value: 'Break' }] },
    { type: 'Carousel' },
    { type: 'TextBlock', text: 'oculto', isVisible: false },
  ],
  actions: [{ type: 'Action.OpenUrl', title: 'Abrir' }],
};

describe('vista previa de Teams', () => {
  it('dibuja textos, menciones, formato, hechos y botones', () => {
    render(<MantineProvider><MensajeTeams tarjeta={tarjeta} /></MantineProvider>);
    const titulo = screen.getByText('⚠️ Agentes excediendo tiempos');
    expect(titulo).toHaveClass('ac-weight-bolder', 'ac-color-attention', 'ac-size-medium');
    expect(screen.getByText('@Ana Gómez')).toHaveClass('ac-mencion');
    expect(screen.getByText('3').tagName).toBe('STRONG');
    expect(screen.getByText('avisos').tagName).toBe('EM');
    expect(screen.getByText('Break')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Abrir' })).toBeDisabled();
    expect(screen.getByText(/Elemento "Carousel"/)).toBeInTheDocument();
    expect(screen.queryByText('oculto')).not.toBeInTheDocument();
  });

  it('nunca interpreta el texto como HTML', () => {
    const peligrosa = { body: [{ type: 'TextBlock', text: '<img src=x onerror=alert(1)>' }] };
    const { container } = render(<MantineProvider><MensajeTeams tarjeta={peligrosa} /></MantineProvider>);
    expect(container.querySelector('img')).toBeNull();
    expect(screen.getByText('<img src=x onerror=alert(1)>')).toBeInTheDocument();
  });
});
