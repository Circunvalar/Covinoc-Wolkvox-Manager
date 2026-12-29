# Cargue de listas y bitácora — diseño

Fecha: 2026-12-29 · Versión objetivo: 4.9.0 · Estado: pendiente de aprobación

## Para qué

Hoy cargar las bases a Wolkvox y llevar la bitácora del día es trabajo manual y repetitivo (subir cada
base, anotar a mano cargue, remarcaciones, gestionado al final del día, si se descargó el informe). La
idea del aplicativo es ahorrar ese tiempo: que el analista escoja qué base va a qué campaña y la app
haga el resto (validar, cargar en bloques, anotar en la bitácora, completar lo gestionado), y que la
bitácora se vea en el archivo de SharePoint (por web) sin escribirla a mano.

## Objetivos

1. Leer los `.csv` de una carpeta configurada por operación y mostrarlos listos para cargar.
2. Validar cada base de forma estricta antes de cargar (encabezado, separador, comillas, espacios).
3. Cargar a la campaña escogida por el analista, partiendo bases grandes en bloques de 10.000.
4. Llevar la bitácora del día en la app y escribirla a un Excel en la carpeta de OneDrive, emparejada
   cada 30 minutos con la bitácora que se edita a mano.
5. Remarcar los no contactados de una campaña predictiva con un botón, contando las remarcaciones.

## No objetivos (por ahora)

- Escribir en SharePoint por la API de Microsoft (necesita permiso de TI).
- Estrategia CONTINUA: las campañas se limpian cada mañana, así que toda base de la bitácora es NUEVA.
- JEFE: queda en blanco hasta definir la lista de valores.
- Limpiar campañas desde la app, remarcaciones programadas.
- Remarcar campañas preview por la API (Wolkvox solo lo permite en predictivas).

## Anti-objetivos (sería un fracaso aunque "funcione")

- Cargar una base con formato dudoso: mejor no cargar y decir por qué.
- Duplicar registros en Wolkvox por reintentar un envío cuyo resultado no se conoce.
- Escribir en la bitácora manual (la que la gente edita): la app solo la lee.
- Perder datos de la bitácora porque el archivo está abierto o OneDrive no sincroniza.
- Guardar o registrar en logs datos de clientes. La base analítica (planta) sigue siendo solo lectura.

## Restricciones conocidas

- Wolkvox `campaign.php?api=add_record&type_campaign=predictive|preview&campaign_id=ID`
  (predictiva además `campaign_status=start|stop`), POST con arreglo JSON, header `wolkvox-token`.
  Máx. 10.000 registros por envío, 60 s por consumo, 2 consumos simultáneos por token, tope diario
  licencias × 1.000. Responde `total_registers`.
- Wolkvox `campaign.php?api=recall_records&campaign_id=ID`, PUT `{"field":"Cod_Machine","value":X}`:
  pone en CLEAN los registros con ese resultado (solo predictivas). Responde `affected_records`.
- Los límites son por token (por operación): cargas de operaciones distintas pueden ir a la vez.
- La app corre en el computador del analista (`ejecutar.bat`): puede leer carpetas locales, incluida
  la carpeta sincronizada de OneDrive.
- Todos los analistas tienen todos los permisos (menos crear usuarios).

## Enfoques considerados para la bitácora

- **A. La app guarda la bitácora en su base interna y genera los Excel desde ahí (elegido).** No se
  pierde nada si el archivo está abierto o bloqueado: se reintenta luego. La bitácora también se
  consulta en la app. El archivo de la app es solo de lectura para las personas.
- B. El Excel es la bitácora: más simple pero frágil (bloqueos, conflictos de OneDrive).
- C. API de Microsoft (Graph): la única que garantiza tiempo real con edición simultánea; necesita TI.

Elegido A por el usuario ("la a esta completisima vamos con esa").

## Diseño

### Configuración

- **Por operación:** carpeta de las bases (ruta local). Se escoge con un explorador de carpetas dentro
  de la app (el navegador no entrega rutas reales). Tipo de marcación de cada campaña predictiva:
  PREDICTIVA, ROBOT o BLASTER (las preview son siempre PREVIEW).
- **General (una bitácora para todas las operaciones):** ruta de la bitácora manual (Excel, solo
  lectura), carpeta de OneDrive donde la app escribe sus dos archivos (bitácora de la app y
  consolidada), carpeta de exportes del cierre del día y pausa entre envíos (por defecto 30 s).

### Formato de las bases (.csv)

Separador `;`, sin comillas, sin espacios alrededor del `;`. Encabezado exacto según el tipo de campaña:

- Predictiva (36 columnas): `customer_name;customer_last_name;id_type;customer_id;age;gender;country;state;city;zone;address;opt1..opt12;tel1..tel10;tel_extra;email;recall`
- Preview (35 columnas): `customer_name;...;tel1..tel10;tel_extra;agent`

Cada columna pasa con el mismo nombre al JSON de Wolkvox, salvo `recall` → `recall_date` y
`agent` → `agent_id`. Cualquier falla de validación bloquea la base y se muestra archivo, línea y motivo:
encabezado distinto, separador distinto de `;`, espacio junto a un `;`, comillas, número de campos
distinto al del encabezado.

### Pantalla "Cargue de listas" (por operación)

Lista los `.csv` de la carpeta (botón actualizar) con: nombre, registros, estado de validación,
troncal detectada. Por cada base el analista escoge campaña (de las de la operación), hora inicio y
hora final de marcación, y marca las que va a cargar. Botón **Cargar**. Se ve el avance de cada base
(bloque n de m) y se puede seguir trabajando en otras pantallas.

**Troncal:** de TEL1..TEL10 se toman los números no vacíos y distintos de `0`; número = últimos 10
dígitos (celular empieza por 3, fijo por 60), prefijo = lo que va antes. Un solo prefijo en toda la
base → esa es la troncal y se codifica en la bitácora. Dos o más prefijos → se muestran y **no carga**.
Números sin prefijo → **no carga** (decisión del constructor: sin prefijo Wolkvox no sabe por dónde marcar).

### Motor de cargue

- Una cola por operación; las bases y sus bloques salen en orden, uno a la vez.
- Cada bloque (≤ 10.000) sale cuando Wolkvox confirmó el anterior, con la pausa configurada (30 s).
- Si Wolkvox **rechaza** el envío con un error explícito: espera y reintenta (hasta 3 veces).
- Si el resultado es **incierto** (se cortó o pasó el tiempo sin respuesta): no se reintenta solo,
  para no duplicar; la base queda en "revisar" mostrando qué bloques sí se confirmaron.
- Registros cargados = suma de `total_registers` confirmados.
- Predictiva: siempre `campaign_status=stop` (las campañas siempre están detenidas al cargar; la app
  solo carga, no inicia ni detiene campañas).
- Logs: solo nombre de archivo, campaña, número de bloque y cantidades. Nunca datos de clientes ni token.

### Bitácora (en la base interna de la app)

Una fila por base cargada por la app en el día. Columnas (mismo encabezado estricto + REMARCACIONES):

| Columna | Valor |
|---|---|
| FECHA | Día del cargue (dd/MM/yyyy) |
| HORA INICIO / HORA FINAL | Horario de marcación escogido al cargar |
| ID_CAMPAÑA / CAMPAÑA | Id y nombre de la campaña en Wolkvox |
| NOMBRE DE LISTA | Nombre del `.csv` sin extensión |
| ESTRATEGIA | NUEVA |
| JEFE | En blanco |
| REGISTROS CARGADOS | Confirmados por Wolkvox |
| TOTAL GESTIONADO | Gestionados de la campaña (mismo conteo del Avance preview), al final del día |
| ESTRATEGIA MARCACION | PREVIEW si la campaña es preview; si la lista dice "BLASTER", BLASTER; si no, el tipo configurado de la campaña predictiva |
| % GESTIÓN | Gestionado ÷ cargados |
| DESCARGA INFORME | Vacío antes de la hora final; OK si el exporte se descargó por la app; ERROR si falló; PDT si pasó la hora final sin descargar |
| TRONCAL | Prefijo(s) detectado(s) |
| OBSERVACION | Texto del cuadro de observaciones de la campaña en la app |
| REMARCACIONES | Remarcaciones de la campaña en el día |

Si se cargan dos bases a la misma campaña el mismo día, Wolkvox las une: la app suma los registros en
la misma fila y une los nombres de lista ("A + B").

**Cierre del día (gestionado + exporte en una sola consulta):** a las 17:00 la app procesa las campañas
activas del día cuya hora final ya pasó (las de hora final posterior, a su hora final). Por campaña
descarga una vez el exporte (campaign_15) y con esa misma descarga:
1. cuenta TOTAL GESTIONADO con la regla del Avance preview (trae código de gestión o `result` ≠ `CLEAN`);
2. genera el exporte en Excel con el formato y nombre de siempre y lo guarda en la **carpeta de
   exportes** (configuración general, carpeta del computador que se escoja);
3. marca DESCARGA INFORME en OK o ERROR.
También a mano con botones: todas, una sola o las seleccionadas (preview y predictivas). El exporte
queda además en el historial de exportes de la operación. Sin guardar datos de clientes en la app.

**Campañas activas del día (para el cierre):** las que tienen una base cargada por la app quedan activas;
las demás campañas de la operación se pueden marcar a mano; todas se reinician cada día.

### Remarcar

Botón **Remarcar no contactados** por campaña predictiva: un PUT `recall_records` por cada resultado
NO-ANSWER, ANSWER-MACHINE, BUSY, ABANDON, FAILED, CONGESTION, UNKNOWN, NA, con la misma pausa. Suma 1
a REMARCACIONES y anota cuántos registros se remarcaron. Para preview, botón **+1 remarcación** (se
remarca a mano en Wolkvox).

### Archivos en OneDrive

- `Bitacora-app.xlsx`: lo que tiene la app, reescrito tras cada cambio (si está bloqueado, se
  reintenta). Solo lectura para las personas.
- `Bitacora-consolidada.xlsx`: cada 30 min (y con botón "Emparejar ahora") la app lee la bitácora
  manual (solo lectura, mismo encabezado) y junta sus filas con las de la app. Es la que se consulta en
  SharePoint por web.
- Escritura segura: el archivo se arma en la carpeta de datos de la app (fuera de OneDrive) y luego
  reemplaza al de OneDrive en un paso, para que OneDrive nunca suba un archivo a medio escribir.
- Si el archivo está abierto (bloqueado), la app muestra "Bitácora pendiente de escribir" y reintenta
  cada 2 minutos. Si una base está en la manual y en la app (misma FECHA, ID_CAMPAÑA y NOMBRE DE
  LISTA), en la consolidada queda solo la fila de la app. Orden: fecha y hora de inicio.

## Lo que queda al constructor

Nombres de tablas y migración (V11+), estructura de clases, textos de pantalla, cómo se pinta el
avance del cargue, formato visual del Excel (tabla con filtros como los demás Excel de la app).

## Pruebas

Con Wolkvox simulado y datos inventados: validaciones (cada regla), partición en bloques, pausa,
reintento en rechazo, sin reintento en resultado incierto, mapeo recall/agent, troncal, bitácora y
archivos (temporal + reemplazo, archivo bloqueado), emparejado con una bitácora manual de prueba,
remarcar (8 peticiones, contador). Prueba final real del usuario con una bitácora de prueba.
