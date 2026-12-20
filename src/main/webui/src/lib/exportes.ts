import type { ResultadoCampanaExporte } from '../api/tipos';

/** Lee la cabecera X-Exporte-Resumen de "Exportar todas" (JSON codificado para URL). */
export function leerResumen(cabecera: string | null): ResultadoCampanaExporte[] {
  if (!cabecera) return [];
  try {
    const datos = JSON.parse(decodeURIComponent(cabecera));
    return Array.isArray(datos) ? datos : [];
  } catch {
    return [];
  }
}

/** Texto de una línea por campaña para el resumen de "Exportar todas". */
export function lineaResumen(r: ResultadoCampanaExporte): string {
  const inicio = `${r.campaignId} · ${r.nombreCampana}: `;
  if (r.resultado === 'ERROR') return `${inicio}falló — ${r.mensaje ?? 'sin detalle'}`;
  const aviso = r.resultado === 'INCOMPLETO'
    ? ` (Wolkvox informó ${r.totalWolkvox ?? 'un total desconocido'}: revísalo)`
    : '';
  return `${inicio}${r.registros ?? 0} registros${aviso}`;
}

/** "Exportadas hoy": campañas cuyo último exporte de hoy no falló. */
export function exportadasHoy(campanas: { exporteHoy: { resultado: string } | null }[]): number {
  return campanas.filter((c) => c.exporteHoy && c.exporteHoy.resultado !== 'ERROR').length;
}
