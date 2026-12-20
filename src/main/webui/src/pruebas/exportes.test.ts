import type { ResultadoCampanaExporte } from '../api/tipos';
import { exportadasHoy, leerResumen, lineaResumen } from '../lib/exportes';

const base: ResultadoCampanaExporte = {
  campaignId: '1021', nombreCampana: 'Cobranza Norte', archivo: '1021-preview-Cobranza Norte-20122026.xlsx',
  registros: 120, totalWolkvox: 120, resultado: 'COMPLETO', mensaje: null,
};

describe('exportes', () => {
  it('lee el resumen de "Exportar todas" (espacios como %20, no como +)', () => {
    const cabecera = encodeURIComponent(JSON.stringify([base]));
    expect(leerResumen(cabecera)).toEqual([base]);
    expect(leerResumen(null)).toEqual([]);
    expect(leerResumen('%E0%A4%A')).toEqual([]);
  });

  it('describe cada campaña del resumen', () => {
    expect(lineaResumen(base)).toBe('1021 · Cobranza Norte: 120 registros');
    expect(lineaResumen({ ...base, resultado: 'INCOMPLETO', registros: 60000, totalWolkvox: 61000 }))
      .toBe('1021 · Cobranza Norte: 60000 registros (Wolkvox informó 61000: revísalo)');
    expect(lineaResumen({ ...base, resultado: 'ERROR', registros: null, mensaje: 'Wolkvox no respondió' }))
      .toBe('1021 · Cobranza Norte: falló — Wolkvox no respondió');
  });

  it('cuenta como exportadas las que no fallaron', () => {
    expect(exportadasHoy([
      { exporteHoy: { resultado: 'COMPLETO' } },
      { exporteHoy: { resultado: 'INCOMPLETO' } },
      { exporteHoy: { resultado: 'ERROR' } },
      { exporteHoy: null },
    ])).toBe(2);
  });
});
