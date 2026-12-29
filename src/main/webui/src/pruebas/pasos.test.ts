import type { Operacion } from '../api/tipos';
import { pasosAlertas } from '../paginas/operacion/alertas/MarcoAlertas';
import { pendientesAlertas } from '../paginas/Panel';

const op: Operacion = {
  id: 1, nombre: 'Cobranzas', division: 'ACTIVITY', vehiculo: 'NORTE', activa: false, periodicidadMinutos: 15,
  servidorWolkvox: '0042', tokenOculto: '••••abcd', tieneWebhook: false, webhookOculto: null, enviarTeams: true,
  incluirTodosLosAgentes: true, coordinadorDefectoNombre: null, coordinadorDefectoCorreo: null, proximoReporte: null,
  ultimoReporte: null, reglasActivas: 0, agentesPlanta: 0, plantaCargadoEn: null, plantaOrigen: 'ARCHIVO',
  skillsSeleccionadas: [], perfilActivo: null, campanas: { total: 0, exportadasHoy: 0 }, carguesHoy: 0, actualizadaEn: null,
  actualizadaPor: null, version: 0,
};

describe('lo que falta para las alertas', () => {
  it('una operación nueva tiene todo pendiente', () => {
    expect(pasosAlertas(op).filter(([, hecho]) => hecho)).toHaveLength(0);
    expect(pendientesAlertas(op)).toEqual([
      'Planta activa sin cargar', 'Sin skills seleccionadas (se reporta todo)', 'Sin enlace de Teams', 'Sin reglas activas',
    ]);
  });

  it('con la planta en la base de datos y sin envío a Teams no pide archivo ni enlace', () => {
    const lista = { ...op, plantaOrigen: 'BASE_DATOS' as const, enviarTeams: false, reglasActivas: 3, skillsSeleccionadas: ['12'], activa: true };
    expect(pasosAlertas(lista).every(([, hecho]) => hecho)).toBe(true);
    expect(pendientesAlertas(lista)).toEqual([]);
  });

  it('pide división y vehículo', () => {
    expect(pendientesAlertas({ ...op, division: null })).toContain('Sin división');
    expect(pendientesAlertas({ ...op, vehiculo: null })).toContain('Sin vehículo');
  });
});
