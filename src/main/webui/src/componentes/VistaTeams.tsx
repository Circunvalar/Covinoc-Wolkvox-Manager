// Vista previa de Adaptive Cards (lo que se ve en Teams). Dibuja los elementos más usados; lo que
// no soporta lo muestra como un recuadro para que se note. Todo el texto va como texto (nunca
// como HTML), así ningún dato puede inyectar código.
import type { CSSProperties, ReactNode } from 'react';

type Item = Record<string, unknown> & { type?: string };

const TAMANOS = ['small', 'medium', 'large', 'extralarge'];
const ESPACIOS = ['none', 'small', 'default', 'medium', 'large', 'extralarge', 'padding'];

const lista = (v: unknown): Item[] => (Array.isArray(v) ? (v as Item[]) : []);
const texto = (v: unknown) => String(v ?? '');

/** La tarjeta envuelta como un mensaje de Teams. */
export function MensajeTeams({ tarjeta, desactualizada = false }: { tarjeta: unknown; desactualizada?: boolean }) {
  const ahora = new Date();
  const horaTexto = `${String(ahora.getHours()).padStart(2, '0')}:${String(ahora.getMinutes()).padStart(2, '0')}`;
  return (
    <div className={`teams${desactualizada ? ' desactualizada' : ''}`} data-testid="vista-teams">
      <div className="teams-mensaje">
        <div className="teams-avatar" aria-hidden="true">W</div>
        <div>
          <div className="teams-cabeza"><strong>Workflows</strong>{horaTexto}</div>
          <TarjetaAdaptable tarjeta={tarjeta as Item} />
        </div>
      </div>
    </div>
  );
}

export function TarjetaAdaptable({ tarjeta }: { tarjeta: Item | null }) {
  const acciones = lista(tarjeta?.actions);
  return (
    <div className="ac-card">
      <Elementos items={lista(tarjeta?.body)} />
      {acciones.length > 0 && <Acciones acciones={acciones} />}
    </div>
  );
}

function Elementos({ items }: { items: Item[] }) {
  const visibles = items.filter((i) => i && i.isVisible !== false);
  return (
    <>
      {visibles.map((item, i) => {
        const esp = texto(item.spacing || 'default').toLowerCase();
        const clases = [i === 0 ? 'ac-primero' : `ac-esp-${ESPACIOS.includes(esp) ? esp : 'default'}`];
        if (item.separator && i > 0) clases.push('ac-separador');
        return <div key={i} className={clases.join(' ')}><Elemento item={item} /></div>;
      })}
    </>
  );
}

function Elemento({ item }: { item: Item }) {
  switch (item.type) {
    case 'TextBlock':
      return <p className={claseTexto(item)}>{conFormato(texto(item.text))}</p>;
    case 'RichTextBlock':
      return (
        <p className={claseTexto(item)}>
          {lista(item.inlines).map((i, n) => (typeof i === 'string'
            ? <span key={n}>{i}</span>
            : <span key={n} className={claseTexto({ ...i, wrap: true }).replace('ac-text', '')}>{conFormato(texto(i.text))}</span>))}
        </p>
      );
    case 'Container': {
      const estilo = texto(item.style).toLowerCase();
      const clase = ['emphasis', 'good', 'attention', 'warning', 'accent'].includes(estilo) ? `ac-container-${estilo}` : '';
      return <div className={clase}><Elementos items={lista(item.items)} /></div>;
    }
    case 'ColumnSet':
      return (
        <div className="ac-columnas">
          {lista(item.columns).filter((c) => c && c.isVisible !== false).map((col, n) => {
            const ancho = col.width === undefined ? 'stretch' : texto(col.width).toLowerCase();
            let clase = 'ac-columna';
            let estilo: CSSProperties | undefined;
            if (ancho === 'auto') clase += ' ac-columna-auto';
            else if (ancho === 'stretch') clase += ' ac-columna-stretch';
            else if (/^\d+px$/.test(ancho)) estilo = { flex: `0 0 ${ancho}` };
            else estilo = { flex: `${Number(ancho) || 1} 1 0` };
            return <div key={n} className={clase} style={estilo}><Elementos items={lista(col.items)} /></div>;
          })}
        </div>
      );
    case 'FactSet':
      return (
        <dl className="ac-hechos">
          {lista(item.facts).map((f, n) => [
            <dt key={`t${n}`}>{conFormato(texto(f.title))}</dt>,
            <dd key={`v${n}`}>{conFormato(texto(f.value))}</dd>,
          ])}
        </dl>
      );
    case 'Image':
      return <span className="ac-imagen">🖼 Imagen{item.altText ? `: ${texto(item.altText)}` : ''}</span>;
    case 'ImageSet':
      return <span className="ac-imagen">🖼 Conjunto de imágenes</span>;
    case 'Table':
      return (
        <table className="ac-tabla">
          <tbody>
            {lista(item.rows).map((fila, n) => (
              <tr key={n} className={claseEstilo('ac-fila', fila.style)}>
                {lista(fila.cells).map((celda, m) => <td key={m} className={claseEstilo('ac-celda', celda.style)}><Elementos items={lista(celda.items)} /></td>)}
              </tr>
            ))}
          </tbody>
        </table>
      );
    case 'ActionSet':
      return <Acciones acciones={lista(item.actions)} />;
    default:
      return <div className="ac-desconocido">Elemento "{texto(item.type)}" (la vista previa no lo dibuja, pero Teams sí lo mostrará)</div>;
  }
}

const ESTILOS = ['emphasis', 'good', 'attention', 'warning', 'accent'];
/** Estilo de fila o celda de tabla (fondo suave, como en Teams). */
function claseEstilo(prefijo: string, estilo: unknown): string | undefined {
  const e = texto(estilo).toLowerCase();
  return ESTILOS.includes(e) ? `${prefijo}-${e}` : undefined;
}

function Acciones({ acciones }: { acciones: Item[] }) {
  return (
    <div className="ac-acciones">
      {acciones.map((a, n) => (
        <button key={n} className="ac-accion" type="button" disabled title="Los botones no funcionan en la vista previa">
          {texto(a.title || a.type)}
        </button>
      ))}
    </div>
  );
}

export function claseTexto(item: Item): string {
  const clases = ['ac-text'];
  const tam = texto(item.size).toLowerCase();
  if (TAMANOS.includes(tam)) clases.push(`ac-size-${tam}`);
  const peso = texto(item.weight).toLowerCase();
  if (peso === 'bolder' || peso === 'lighter') clases.push(`ac-weight-${peso}`);
  const color = texto(item.color).toLowerCase();
  if (color && color !== 'default') clases.push(`ac-color-${color}`);
  if (item.isSubtle) clases.push('ac-subtle');
  const alin = texto(item.horizontalAlignment).toLowerCase();
  if (alin === 'center' || alin === 'right') clases.push(`ac-align-${alin}`);
  if (item.wrap === false) clases.push('no-wrap');
  return clases.join(' ');
}

/** <at>Nombre</at> -> @Nombre resaltado; **negrita** y _cursiva_ como en Teams. */
export function conFormato(valor: string): ReactNode[] {
  const partes: ReactNode[] = [];
  const patron = /<at>(.*?)<\/at>|\*\*(.+?)\*\*|(?<![\w])_(.+?)_(?![\w])/g;
  let ultimo = 0;
  let m: RegExpExecArray | null;
  let n = 0;
  while ((m = patron.exec(valor)) !== null) {
    if (m.index > ultimo) partes.push(valor.substring(ultimo, m.index));
    if (m[1] !== undefined) partes.push(<span key={n++} className="ac-mencion">@{m[1]}</span>);
    else if (m[2] !== undefined) partes.push(<strong key={n++}>{m[2]}</strong>);
    else partes.push(<em key={n++}>{m[3]}</em>);
    ultimo = patron.lastIndex;
  }
  if (ultimo < valor.length) partes.push(valor.substring(ultimo));
  return partes;
}
