import { fechaHora, hora, minutosAHora, numero, sumarDias } from '../lib/formato';

describe('formatos', () => {
  it('muestra fecha y hora sin convertir de zona', () => {
    expect(fechaHora('2026-12-20T15:05:59')).toBe('20/12/2026 15:05');
    expect(fechaHora(null)).toBe('—');
    expect(hora('2026-12-20T07:30:00')).toBe('07:30');
    expect(hora(undefined)).toBe('—');
  });

  it('convierte minutos a h:mm:ss', () => {
    expect(minutosAHora(15)).toBe('0:15:00');
    expect(minutosAHora(90.5)).toBe('1:30:30');
    expect(minutosAHora(0)).toBe('');
    expect(minutosAHora(Number.NaN)).toBe('');
  });

  it('suma días sin saltarse fechas por la zona horaria', () => {
    expect(sumarDias('2026-12-20', -6)).toBe('2026-12-14');
    expect(sumarDias('2026-03-01', -1)).toBe('2026-02-28');
    expect(sumarDias('2026-12-31', 1)).toBe('2027-01-01');
  });

  it('separa miles', () => {
    expect(numero(60000)).toMatch(/^60.000$/);
    expect(numero(null)).toBe('—');
  });
});
