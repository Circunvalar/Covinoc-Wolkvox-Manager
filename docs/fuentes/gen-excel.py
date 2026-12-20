import json, re, sys
from openpyxl import Workbook
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.datavalidation import DataValidation
from openpyxl.formatting.rule import CellIsRule, FormulaRule

D = json.load(open(sys.argv[1]))
OUT = sys.argv[2]
P = D['PROYECTO']

AZUL = '1F4E79'
F = 'Arial'
fuente = Font(name=F, size=10)
negrita = Font(name=F, size=10, bold=True)
enc_font = Font(name=F, size=10, bold=True, color='FFFFFF')
enc_fill = PatternFill('solid', fgColor=AZUL)
gris = PatternFill('solid', fgColor='F2F2F2')
amarillo = PatternFill('solid', fgColor='FFF2CC')
fino = Side(style='thin', color='BFBFBF')
borde = Border(left=fino, right=fino, top=fino, bottom=fino)
envolver = Alignment(wrap_text=True, vertical='top')

ALL_REQ = [r[0] for r in D['REQUISITOS']] + [r[0] for r in D['RNF']]

def expandir(texto):
    """'RF-EXP-01 a RF-EXP-08, RF-EXP-14' -> lista de IDs existentes."""
    res = []
    for parte in re.split(r',\s*', texto):
        m = re.match(r'(R[A-Z]*-?[A-Z]*-?)(\d+)\s+a\s+(R[A-Z]*-?[A-Z]*-?)(\d+)', parte.strip())
        if m:
            pref, a, b = m.group(1), int(m.group(2)), int(m.group(4))
            ancho = len(m.group(2))
            for n in range(a, b + 1):
                rid = f'{pref}{str(n).zfill(ancho)}'
                if rid in ALL_REQ:
                    res.append(rid)
        else:
            rid = parte.strip()
            if rid in ALL_REQ:
                res.append(rid)
    return res

def hoja(wb, nombre, encabezados, filas, anchos, titulo=None, entrada=None):
    ws = wb.create_sheet(nombre)
    fila0 = 1
    if titulo:
        ws.cell(1, 1, titulo).font = Font(name=F, size=13, bold=True, color=AZUL)
        fila0 = 3
    for j, e in enumerate(encabezados, 1):
        c = ws.cell(fila0, j, e)
        c.font, c.fill, c.border, c.alignment = enc_font, enc_fill, borde, Alignment(wrap_text=True, vertical='center')
    for i, f in enumerate(filas, fila0 + 1):
        for j, v in enumerate(f, 1):
            c = ws.cell(i, j, v)
            c.font, c.border, c.alignment = fuente, borde, envolver
            if entrada and j in entrada:
                c.fill = amarillo
            elif (i - fila0) % 2 == 0:
                c.fill = gris
    for j, w in enumerate(anchos, 1):
        ws.column_dimensions[get_column_letter(j)].width = w
    ws.freeze_panes = ws.cell(fila0 + 1, 2)
    ws.auto_filter.ref = f'A{fila0}:{get_column_letter(len(encabezados))}{fila0 + len(filas)}'
    return ws, fila0

wb = Workbook()
wb.remove(wb.active)

# ---------------- Portada
ws = wb.create_sheet('Portada')
ws['A1'] = P['nombre']; ws['A1'].font = Font(name=F, size=16, bold=True, color=AZUL)
ws['A2'] = 'Requisitos, historias, casos de prueba y matriz de trazabilidad'; ws['A2'].font = Font(name=F, size=12, color='595959')
datos = [('Área', P['area']), ('Responsable', P['responsable']), ('Cargo', P['cargo']), ('Versión', P['version']), ('Fecha', P['fecha']), ('Estado', P['estado']), ('Líder del área', P['lider'] + ' — ' + P['cargoLider'])]
for i, (k, v) in enumerate(datos, 4):
    ws.cell(i, 1, k).font = negrita; ws.cell(i, 2, v).font = fuente
r = 4 + len(datos) + 1
ws.cell(r, 1, 'Hojas').font = Font(name=F, size=12, bold=True, color=AZUL)
hojas = [
    ('Resumen', 'Totales calculados con fórmulas a partir de las demás hojas.'),
    ('Requisitos', 'Requisitos funcionales (RF) y no funcionales (RNF) con prioridad y estado.'),
    ('Casos de uso', 'Resumen de los casos de uso y los requisitos que cubren.'),
    ('Historias', 'Historias de usuario con criterios de aceptación.'),
    ('Casos de prueba', 'Casos de prueba con columnas para registrar la ejecución.'),
    ('Trazabilidad', 'Requisito → casos de uso → historias → casos de prueba, y cobertura.'),
    ('Matriz req-prueba', 'Matriz de requisitos contra casos de prueba (X = la prueba verifica el requisito).'),
    ('Riesgos', 'Riesgos del proyecto y su mitigación.'),
    ('Pendientes', 'Decisiones: respuestas recibidas y preguntas abiertas.'),
]
for i, (k, v) in enumerate(hojas, r + 1):
    ws.cell(i, 1, k).font = negrita; ws.cell(i, 2, v).font = fuente
r = r + len(hojas) + 2
ws.cell(r, 1, 'Leyenda').font = Font(name=F, size=12, bold=True, color=AZUL)
ws.cell(r + 1, 1, '').fill = amarillo
ws.cell(r + 1, 2, 'Celdas amarillas (hoja Casos de prueba): se llenan al ejecutar las pruebas. Estado: Pendiente, Aprobado, Fallido o Bloqueado.').font = fuente
ws.cell(r + 2, 1, 'Prioridad').font = negrita
ws.cell(r + 2, 2, 'MoSCoW: M = debe, S = debería, C = podría, W = no en esta fase.').font = fuente
ws.cell(r + 3, 1, 'Estado').font = negrita
ws.cell(r + 3, 2, 'Acordado = definido con el responsable. Propuesto = sugerido por el equipo técnico, pendiente de validar.').font = fuente
ws.cell(r + 4, 1, '[POR CONFIRMAR]').font = negrita
ws.cell(r + 4, 2, 'Dato que falta confirmar con el área; no se supuso ningún valor.').font = fuente
ws.column_dimensions['A'].width = 22; ws.column_dimensions['B'].width = 110

# ---------------- Requisitos
filas = [[r[0], 'Funcional', r[1], r[2], r[3], 'Acordado' if r[4] == 'A' else 'Propuesto'] for r in D['REQUISITOS']] + \
        [[r[0], 'No funcional', r[1], r[2], r[3], 'Acordado' if r[4] == 'A' else 'Propuesto'] for r in D['RNF']]
wsR, r0R = hoja(wb, 'Requisitos', ['ID', 'Tipo', 'Módulo / categoría', 'Requisito', 'Prioridad', 'Estado'], filas, [12, 13, 20, 90, 10, 12])
nReq = len(filas)

# ---------------- Casos de uso
filas = [[c['id'], c['nombre'], c['actor'], c['objetivo'], c['pre'], '\n'.join(f'{i+1}. {s}' for i, s in enumerate(c['flujo'])), '\n'.join(c['alternos']), c['post'], c['req']] for c in D['CASOS_USO']]
hoja(wb, 'Casos de uso', ['ID', 'Caso de uso', 'Actor', 'Objetivo', 'Precondiciones', 'Flujo principal', 'Flujos alternos', 'Postcondiciones', 'Requisitos'], filas, [8, 26, 20, 30, 24, 55, 45, 24, 22])

# ---------------- Historias
filas = [[h[0], h[1], f'Como {h[2]} quiero {h[3]} para {h[4]}.', '\n'.join(f'{i+1}. {c}' for i, c in enumerate(h[7])), h[5], 'Acordado' if h[6] == 'A' else 'Propuesto', h[8], '[POR CONFIRMAR]'] for h in D['HISTORIAS']]
hoja(wb, 'Historias', ['ID', 'Épica', 'Historia', 'Criterios de aceptación (Dado / Cuando / Entonces)', 'Prioridad', 'Estado', 'Requisitos', 'Estimación'], filas, [8, 24, 50, 75, 10, 12, 24, 16])

# ---------------- Casos de prueba
filas = [[c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], 'Pendiente', '', '', ''] for c in D['PRUEBAS']]
wsP, r0P = hoja(wb, 'Casos de prueba', ['ID', 'Caso de prueba', 'Nivel', 'Requisitos', 'Precondición', 'Pasos', 'Resultado esperado', 'Prioridad', 'Estado ejecución', 'Fecha ejecución', 'Ejecutado por', 'Observaciones'],
                filas, [8, 32, 13, 22, 32, 30, 42, 10, 15, 14, 18, 30], entrada={9, 10, 11, 12})
nP = len(filas)
dv = DataValidation(type='list', formula1='"Pendiente,Aprobado,Fallido,Bloqueado"', allow_blank=False)
wsP.add_data_validation(dv); dv.add(f'I{r0P+1}:I{r0P+nP}')
for col in range(r0P + 1, r0P + nP + 1):
    wsP.cell(col, 10).number_format = 'dd/mm/yyyy'
rngE = f'I{r0P+1}:I{r0P+nP}'
wsP.conditional_formatting.add(rngE, CellIsRule(operator='equal', formula=['"Aprobado"'], fill=PatternFill('solid', fgColor='C6EFCE'), font=Font(name=F, color='006100')))
wsP.conditional_formatting.add(rngE, CellIsRule(operator='equal', formula=['"Fallido"'], fill=PatternFill('solid', fgColor='FFC7CE'), font=Font(name=F, color='9C0006')))

# ---------------- Trazabilidad
cu_por = {r: [] for r in ALL_REQ}; hu_por = {r: [] for r in ALL_REQ}; cp_por = {r: [] for r in ALL_REQ}
for c in D['CASOS_USO']:
    for r in expandir(c['req']): cu_por[r].append(c['id'])
for h in D['HISTORIAS']:
    for r in expandir(h[8]): hu_por[r].append(h[0])
for c in D['PRUEBAS']:
    for r in expandir(c[3]): cp_por[r].append(c[0])

# Matriz req x prueba (fuente de la cobertura por fórmula)
ws = wb.create_sheet('Matriz req-prueba')
ws.cell(1, 1, 'Matriz de requisitos contra casos de prueba (X = la prueba verifica el requisito)').font = Font(name=F, size=13, bold=True, color=AZUL)
cps = [c[0] for c in D['PRUEBAS']]
ws.cell(3, 1, 'Requisito').font = enc_font; ws.cell(3, 1).fill = enc_fill
ws.cell(3, 2, 'N.º pruebas').font = enc_font; ws.cell(3, 2).fill = enc_fill
for j, cp in enumerate(cps, 3):
    c = ws.cell(3, j, cp); c.font = enc_font; c.fill = enc_fill
    c.alignment = Alignment(text_rotation=90, horizontal='center')
    ws.column_dimensions[get_column_letter(j)].width = 3.6
ultima = get_column_letter(2 + len(cps))
for i, rid in enumerate(ALL_REQ, 4):
    ws.cell(i, 1, rid).font = negrita
    for j, cp in enumerate(cps, 3):
        c = ws.cell(i, j, 'X' if cp in cp_por[rid] else None)
        c.font = fuente; c.alignment = Alignment(horizontal='center'); c.border = borde
    f = ws.cell(i, 2, f'=COUNTIF(C{i}:{ultima}{i},"X")'); f.font = fuente; f.number_format = '0'; f.border = borde
ws.column_dimensions['A'].width = 12; ws.column_dimensions['B'].width = 11
ws.freeze_panes = 'C4'
ws.conditional_formatting.add(f'B4:B{3+len(ALL_REQ)}', CellIsRule(operator='equal', formula=['0'], fill=PatternFill('solid', fgColor='FFC7CE')))

filas = []
for rid in ALL_REQ:
    filas.append([rid, None, None, ', '.join(cu_por[rid]) or '—', ', '.join(hu_por[rid]) or '—', ', '.join(cp_por[rid]) or '—', None, None])
wsT, r0T = hoja(wb, 'Trazabilidad', ['Requisito', 'Prioridad', 'Estado', 'Casos de uso', 'Historias', 'Casos de prueba', 'N.º pruebas', 'Cubierto'], filas, [12, 10, 12, 22, 22, 40, 11, 11],
                titulo='Matriz de trazabilidad: requisito → caso de uso → historia → prueba')
for i in range(r0T + 1, r0T + 1 + len(ALL_REQ)):
    wsT.cell(i, 2, f'=INDEX(Requisitos!$E:$E,MATCH(A{i},Requisitos!$A:$A,0))')
    wsT.cell(i, 3, f'=INDEX(Requisitos!$F:$F,MATCH(A{i},Requisitos!$A:$A,0))')
    wsT.cell(i, 7, f"=INDEX('Matriz req-prueba'!$B:$B,MATCH(A{i},'Matriz req-prueba'!$A:$A,0))").number_format = '0'
    wsT.cell(i, 8, f'=IF(B{i}="W","No aplica",IF(G{i}>0,"Sí","No"))')
rngC = f'H{r0T+1}:H{r0T+len(ALL_REQ)}'
wsT.conditional_formatting.add(rngC, CellIsRule(operator='equal', formula=['"No"'], fill=PatternFill('solid', fgColor='FFC7CE'), font=Font(name=F, color='9C0006')))

# ---------------- Riesgos / Pendientes
hoja(wb, 'Riesgos', ['ID', 'Riesgo', 'Impacto', 'Probabilidad', 'Mitigación'], D['RIESGOS'], [8, 55, 10, 13, 60])
hoja(wb, 'Pendientes', ['#', 'Pregunta', 'Afecta a', 'Respuesta', 'Estado', 'Fecha'], [p + ['20/12/2026' if p[3] else ''] for p in D['PENDIENTES']], [6, 60, 25, 70, 14, 12], entrada={4, 5, 6})

# ---------------- Resumen (fórmulas)
ws = wb.create_sheet('Resumen', 1)
ws['A1'] = 'Resumen'; ws['A1'].font = Font(name=F, size=14, bold=True, color=AZUL)
rq = f'Requisitos!$A${r0R+1}:$F${r0R+nReq}'
def bloque(fila, titulo, filas_):
    ws.cell(fila, 1, titulo).font = Font(name=F, size=11, bold=True, color=AZUL)
    for k, (etq, formula) in enumerate(filas_, fila + 1):
        ws.cell(k, 1, etq).font = fuente
        c = ws.cell(k, 2, formula); c.font = fuente; c.number_format = '0'
    return fila + len(filas_) + 2
RA, RB, RE, RF = (f'Requisitos!$A${r0R+1}:$A${r0R+nReq}', f'Requisitos!$B${r0R+1}:$B${r0R+nReq}', f'Requisitos!$E${r0R+1}:$E${r0R+nReq}', f'Requisitos!$F${r0R+1}:$F${r0R+nReq}')
f = 3
f = bloque(f, 'Requisitos', [
    ('Total', f'=COUNTA({RA})'),
    ('Funcionales', f'=COUNTIF({RB},"Funcional")'),
    ('No funcionales', f'=COUNTIF({RB},"No funcional")'),
    ('Prioridad M (debe)', f'=COUNTIF({RE},"M")'),
    ('Prioridad S (debería)', f'=COUNTIF({RE},"S")'),
    ('Prioridad C (podría)', f'=COUNTIF({RE},"C")'),
    ('Prioridad W (fase posterior)', f'=COUNTIF({RE},"W")'),
    ('Acordados', f'=COUNTIF({RF},"Acordado")'),
    ('Propuestos (por validar)', f'=COUNTIF({RF},"Propuesto")'),
])
TB, TH = f'Trazabilidad!$B${r0T+1}:$B${r0T+len(ALL_REQ)}', f'Trazabilidad!$H${r0T+1}:$H${r0T+len(ALL_REQ)}'
inicio_cob = f
f = bloque(f, 'Cobertura de pruebas', [
    ('Requisitos M con al menos una prueba', f'=COUNTIFS({TB},"M",{TH},"Sí")'),
    ('Requisitos M sin prueba', f'=COUNTIFS({TB},"M",{TH},"No")'),
    ('Cobertura de requisitos M', f'=IFERROR(B{inicio_cob+1}/COUNTIF({TB},"M"),0)'),
    ('Requisitos S/C sin prueba', f'=COUNTIFS({TB},"S",{TH},"No")+COUNTIFS({TB},"C",{TH},"No")'),
])
ws.cell(inicio_cob + 3, 2).number_format = '0.0%'
PN, PE = f"'Casos de prueba'!$C${r0P+1}:$C${r0P+nP}", f"'Casos de prueba'!$I${r0P+1}:$I${r0P+nP}"
inicio_ej = f
f = bloque(f, 'Casos de prueba por nivel', [(n, f'=COUNTIF({PN},"{n}")') for n in ['Unitaria', 'Integración', 'Sistema', 'No funcional', 'Aceptación']] + [('Total', f"=COUNTA('Casos de prueba'!$A${r0P+1}:$A${r0P+nP})")])
inicio_ej = f
f = bloque(f, 'Ejecución de pruebas', [(n, f'=COUNTIF({PE},"{n}")') for n in ['Pendiente', 'Aprobado', 'Fallido', 'Bloqueado']] + [('Avance (aprobadas / total)', f"=IFERROR(B{inicio_ej+2}/COUNTA('Casos de prueba'!$A${r0P+1}:$A${r0P+nP}),0)")])
ws.cell(inicio_ej + 5, 2).number_format = '0.0%'
f = bloque(f, 'Otros', [
    ('Casos de uso', f"=COUNTA('Casos de uso'!$A$2:$A$200)"),
    ('Historias de usuario', '=COUNTA(Historias!$A$2:$A$200)'),
    ('Riesgos', '=COUNTA(Riesgos!$A$2:$A$200)'),
    ('Decisiones registradas', '=COUNTA(Pendientes!$A$2:$A$200)'),
    ('Decisiones abiertas', '=COUNTIF(Pendientes!$E$2:$E$200,"Abierto")'),
])
ws.column_dimensions['A'].width = 40; ws.column_dimensions['B'].width = 14

wb.save(OUT)
print('ok', OUT)
