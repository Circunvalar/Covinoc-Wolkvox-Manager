// Formatos de fechas y tiempos. Las fechas llegan como "2026-10-20T15:15:00" en la hora local de
// la operación: se muestran tal cual, sin convertir de zona.

/** "2026-10-20T15:15:00" -> "20/10/2026 15:15" */
export function fechaHora(iso: string | null | undefined): string {
  if (!iso) return '—';
  const [fecha, hora = ''] = iso.split('T');
  const [a, m, d] = fecha.split('-');
  return `${d}/${m}/${a} ${hora.substring(0, 5)}`.trim();
}

/** "2026-10-20T15:15:00" -> "15:15" */
export function hora(iso: string | null | undefined): string {
  if (!iso) return '—';
  return (iso.split('T')[1] || '').substring(0, 5) || '—';
}

/** Minutos (con decimales) -> "0:15:00". Vacío si no es un número positivo. */
export function minutosAHora(minutos: number): string {
  const total = Math.round(Number(minutos) * 60);
  if (!Number.isFinite(total) || total <= 0) return '';
  const hh = Math.floor(total / 3600);
  const mm = Math.floor((total % 3600) / 60);
  const ss = total % 60;
  return `${hh}:${String(mm).padStart(2, '0')}:${String(ss).padStart(2, '0')}`;
}

/** "2026-10-20" + n días -> "2026-10-xx" (sin problemas de zona horaria). */
export function sumarDias(fechaIso: string, dias: number): string {
  const f = new Date(fechaIso + 'T12:00:00');
  f.setDate(f.getDate() + dias);
  const dd = String(f.getDate()).padStart(2, '0');
  const mm = String(f.getMonth() + 1).padStart(2, '0');
  return `${f.getFullYear()}-${mm}-${dd}`;
}

/** 1234 -> "1.234" */
export function numero(n: number | null | undefined): string {
  return n === null || n === undefined ? '—' : n.toLocaleString('es-CO');
}
