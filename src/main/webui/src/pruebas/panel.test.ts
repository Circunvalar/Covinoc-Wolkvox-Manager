import type { Operacion } from '../api/tipos';
import { estadoCuadro, filtrarOperaciones } from '../paginas/Panel';

const base: Operacion = {
  id: 1, nombre: 'Recaudo Norte', division: 'ASSET', vehiculo: 'NORTE', activa: true, periodicidadMinutos: 30,
  servidorWolkvox: '0012', tokenOculto: '••••abcd', tieneWebhook: true, webhookOculto: 'ejemplo.com', enviarTeams: true,
  incluirTodosLosAgentes: true, coordinadorDefectoNombre: null, coordinadorDefectoCorreo: null,
  proximoReporte: '2026-12-29T10:30:00', ultimoReporte: null, reglasActivas: 2, agentesPlanta: 5, plantaCargadoEn: null,
  plantaOrigen: 'ARCHIVO', skillsSeleccionadas: ['12'], perfilActivo: null, campanas: { total: 5, exportadasHoy: 2 },
  carguesHoy: 1, actualizadaEn: null, actualizadaPor: null, version: 0,
};

describe('estado de cada cuadro de operación', () => {
  it('encendidas y completas: cada cuánto y el próximo reporte', () => {
    expect(estadoCuadro(base)).toEqual({ tipo: 'ok', texto: 'Cada 30 min, próximo 10:30' });
  });
  it('apagadas', () => {
    expect(estadoCuadro({ ...base, activa: false })).toEqual({ tipo: 'apagado', texto: 'Alertas apagadas' });
  });
  it('el error del último reporte va primero, aunque estén apagadas', () => {
    const ultimo = { id: 9, estado: 'ERROR' as const, inicio: '2026-12-29T09:30:00', alertas: 0, motivoError: 'x' };
    expect(estadoCuadro({ ...base, activa: false, ultimoReporte: ultimo })).toEqual({ tipo: 'error', texto: 'Error en el último reporte' });
  });
  it('encendidas pero les falta algo', () => {
    expect(estadoCuadro({ ...base, agentesPlanta: 0 })).toEqual({ tipo: 'aviso', texto: 'Falta la planta' });
    expect(estadoCuadro({ ...base, tieneWebhook: false })).toEqual({ tipo: 'aviso', texto: 'Falta el enlace de Teams' });
    expect(estadoCuadro({ ...base, reglasActivas: 0 })).toEqual({ tipo: 'aviso', texto: 'Sin reglas activas' });
  });
});

describe('buscador y filtro de operaciones', () => {
  const lista: Operacion[] = [
    base,
    { ...base, id: 2, nombre: 'Fianzas Sur', division: 'ACTIVITY', servidorWolkvox: '0031', vehiculo: 'SUR' },
    { ...base, id: 3, nombre: 'Retención Hogar', division: 'SEP', servidorWolkvox: '0045', vehiculo: 'HOGAR' },
    { ...base, id: 4, nombre: 'Nueva', division: null, servidorWolkvox: '0099', vehiculo: null },
  ];
  const ids = (l: Operacion[]) => l.map((o) => o.id);
  it('sin filtro devuelve todas', () => expect(ids(filtrarOperaciones(lista, '', 'TODAS'))).toEqual([1, 2, 3, 4]));
  it('por división', () => {
    expect(ids(filtrarOperaciones(lista, '', 'SEP'))).toEqual([3]);
    expect(ids(filtrarOperaciones(lista, '', 'SIN'))).toEqual([4]);
  });
  it('busca por nombre sin importar tildes ni mayúsculas, y por servidor', () => {
    expect(ids(filtrarOperaciones(lista, 'retencion', 'TODAS'))).toEqual([3]);
    expect(ids(filtrarOperaciones(lista, 'FIANZAS', 'TODAS'))).toEqual([2]);
    expect(ids(filtrarOperaciones(lista, '0031', 'TODAS'))).toEqual([2]);
    expect(ids(filtrarOperaciones(lista, 'norte', 'ACTIVITY'))).toEqual([]);
  });
});
