# Cargue de listas y bitácora — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Cargar los `.csv` de la carpeta de cada operación a Wolkvox con validación estricta, llevar la
bitácora del día en la app, escribirla a OneDrive (app + consolidada con la manual), remarcar no
contactados y cerrar el día a las 17:00 (gestionado + exporte en una sola consulta).

**Architecture:** Paquete nuevo `com.covinoc.wolkvox.cargue` (validación, cliente Wolkvox de escritura,
motor de cargue por operación, remarcar) y `com.covinoc.wolkvox.bitacora` (filas del día en H2, Excel de
la app y consolidado, cierre del día). La bitácora vive en la base interna (fuente de verdad); los Excel
se generan desde ahí. Front: página "Cargue de listas" por operación, página global "Bitácora", ajustes
en Configuración general y en Datos de la operación.

**Tech Stack:** Quarkus 3.39 / Java 21, Panache, Flyway (V11), Apache POI, java.net.http; React 19 + Mantine 8.

**Spec:** `docs/superpowers/specs/2026-12-29-cargue-listas-bitacora-design.md`

## Global Constraints

- Base analítica (planta): solo lectura. Bitácora manual: solo lectura.
- Nunca datos de clientes ni token en logs, auditoría ni base interna: solo archivo, campaña, bloque y cantidades.
- Datos de prueba siempre inventados.
- Separador `;`, sin comillas, sin espacios junto al `;`; encabezados exactos (spec, "Formato de las bases").
- `recall` → `recall_date`, `agent` → `agent_id`; el resto de columnas pasan con su mismo nombre.
- Máx. 10.000 registros por envío; pausa por defecto 30 s tras cada confirmación; un envío a la vez por operación.
- Predictiva: siempre `campaign_status=stop`.
- No contactados: `NO-ANSWER, ANSWER-MACHINE, BUSY, ABANDON, FAILED, CONGESTION, UNKNOWN, NA`.
- Cierre del día: 17:00 (o a la hora final si es posterior).
- Archivos: `Bitacora-app.xlsx`, `Bitacora-consolidada.xlsx`; reintento de escritura cada 2 min; emparejado cada 30 min.
- Encabezado de la bitácora: `FECHA, HORA INICIO, HORA FINAL, ID_CAMPAÑA, NOMBRE DE LISTA, CAMPAÑA, ESTRATEGIA, JEFE, REGISTROS CARGADOS, TOTAL GESTIONADO, ESTRATEGIA MARCACION, % GESTIÓN, DESCARGA INFORME, TRONCAL, OBSERVACION, REMARCACIONES`.
- Versión 4.9.0 en pom.xml, ejecutar.bat, README.md y src/main/webui/package.json.
- Commits con las líneas Co-Authored-By / Claude-Session de la sesión. Nada a main sin "Pasar a main".

## Review Focus

1. CSV con BOM UTF-8 al inicio o fin de línea `\r\n` (Excel en Windows): debe validar igual que sin BOM / con `\n` → test en Task 1.
2. CSV en Windows-1252 (tildes, Ñ) en vez de UTF-8: los nombres no deben quedar con `�` → leer UTF-8 y, si no es UTF-8 válido, Windows-1252; test en Task 1.
3. Línea vacía al final del archivo: no es un registro ni un error → test en Task 1.
4. Cerrar la app a mitad de un cargue: al volver, la base queda en "revisar" con los bloques confirmados, no "cargando" para siempre → test en Task 4.
5. Bitácora manual con filas en blanco, encabezado con espacios o fechas como número de Excel: el emparejado no debe fallar ni perder filas → test en Task 6.

---

### Task 1: Validación y lectura de bases

**Files:**
- Create: `src/main/java/com/covinoc/wolkvox/cargue/FormatoBase.java`, `ValidadorBase.java`, `BaseLeida.java`, `Troncal.java`
- Test: `src/test/java/com/covinoc/wolkvox/cargue/ValidadorBaseTest.java`

**Interfaces:**
- Produces:
  - `enum FormatoBase { PREDICTIVA, PREVIEW; List<String> columnas(); static FormatoBase de(TipoCampana) }` (columnas exactas del spec).
  - `record Problema(int linea, String motivo)`.
  - `record BaseLeida(String archivo, FormatoBase formato, int registros, List<Problema> problemas, Troncal.Resultado troncal) { boolean cargable(); }` — `cargable` = sin problemas y troncal única.
  - `ValidadorBase.validar(Path csv, FormatoBase f) -> BaseLeida` (no guarda filas en memoria más allá de lo necesario).
  - `ValidadorBase.leer(Path csv, FormatoBase f) -> Iterator<List<ObjectNode>>` en bloques de 10.000, ya con `recall_date`/`agent_id`.
  - `Troncal.analizar(Iterable<String> telefonos) -> Troncal.Resultado(Set<String> prefijos, int sinPrefijo)`; `unica()` = 1 prefijo y 0 sin prefijo.

- [ ] **Step 1: Write the failing tests** (datos inventados, archivos en carpeta temporal):
  - `baseCorrectaPredictiva`: encabezado de 36 columnas + 3 filas → `registros()==3`, sin problemas, troncal `{"957"}`, `cargable()`.
  - `encabezadoDistinto`: preview con columna `email` → problema línea 1 "encabezado".
  - `separadorTabulacion`, `espacioJuntoAlSeparador` (`"a ;b"` y `"a; b"`), `comillas`, `camposDeMas`, `camposDeMenos` → cada uno con su línea y `cargable()==false`.
  - `dosTroncales` (`95731...` y `94731...`) → `prefijos()=={"94","957"}` o equivalente y no cargable; `sinPrefijo` (`3001234567`) → no cargable; teléfonos `0` y vacíos ignorados.
  - `bomYCrLf`, `windows1252`, `lineaVaciaAlFinal` (Review Focus 1–3).
  - `mapeo`: en `leer`, la columna `recall` sale como `recall_date` y `agent` como `agent_id`; 25.000 filas → bloques de 10.000, 10.000, 5.000.
- [ ] **Step 2:** `mvn -B test -Dtest=ValidadorBaseTest` → FAIL (clases no existen).
- [ ] **Step 3:** Implementar. Prefijo = dígitos antes de los últimos 10; número válido si los últimos 10 empiezan por `3` o `60`.
- [ ] **Step 4:** `mvn -B test -Dtest=ValidadorBaseTest` → PASS.
- [ ] **Step 5:** Commit "Validación estricta de bases para el cargue".

### Task 2: Persistencia y configuración (V11)

**Files:**
- Create: `src/main/resources/db/migration/V11__cargue_y_bitacora.sql`, `persistencia/FilaBitacora.java`, `persistencia/AjustesBitacora.java`
- Modify: `persistencia/Operacion.java` (campo `carpetaBases`), `persistencia/Campana.java` (campos `tipoMarcacion`, `activaDia`)
- Test: `src/test/java/com/covinoc/wolkvox/bitacora/PersistenciaBitacoraTest.java` (@QuarkusTest)

**Interfaces:**
- Produces:
  - Tabla `fila_bitacora`: id, fecha (DATE), operacion_id, campana_id, campaign_id, nombre_campana, nombre_lista, hora_inicio, hora_final (VARCHAR 5), registros_cargados INT, total_gestionado INT NULL, estrategia_marcacion, descarga_informe (NULL/OK/ERROR), troncal, remarcaciones INT, estado_cargue (EN_COLA/CARGANDO/CARGADA/REVISAR/ERROR), bloques_confirmados INT, bloques_total INT, mensaje VARCHAR(1000), usuario, creada_en.
  - Tabla `observacion_campana`: fecha, campana_id, texto VARCHAR(2000) (una por campaña y día).
  - Tabla `ajustes_bitacora` (una fila id=1): ruta_manual, carpeta_salida, carpeta_exportes, pausa_segundos INT DEFAULT 30, ultimo_emparejado TIMESTAMP, pendiente_escribir BOOLEAN.
  - `operacion.carpeta_bases VARCHAR(1000)`, `campana.tipo_marcacion VARCHAR(20) DEFAULT 'PREDICTIVA'` (PREDICTIVA/ROBOT/BLASTER), `campana.activa_dia DATE NULL` (activa si = hoy; así se reinicia sola cada día).
  - `FilaBitacora.delDia(LocalDate) -> List<FilaBitacora>`, `FilaBitacora.buscar(LocalDate, long campanaId) -> Optional<FilaBitacora>`.
  - `AjustesBitacora.actuales() -> AjustesBitacora` (crea la fila si no existe).
- [ ] **Step 1:** Test: guardar y leer una fila; `activa_dia` de ayer no cuenta como activa hoy; ajustes por defecto `pausaSegundos==30`.
- [ ] **Step 2:** Ejecutar → FAIL. **Step 3:** migración + entidades. **Step 4:** PASS (incluye que Flyway migra sobre una base V10).
- [ ] **Step 5:** Commit "Tablas de la bitácora y ajustes del cargue (V11)".

### Task 3: Cliente Wolkvox de escritura

**Files:**
- Create: `src/main/java/com/covinoc/wolkvox/cargue/ClienteCargueWolkvox.java`, `cargue/ResultadoEnvio.java`
- Test: `src/test/java/com/covinoc/wolkvox/cargue/ClienteCargueWolkvoxTest.java` (servidor HTTP falso local)

**Interfaces:**
- Consumes: el mismo patrón de `ClienteCampanasWolkvox` (URL con `config.wolkvox().urlApi()`, `destinos.urlWolkvox`, header `wolkvox-token`, `WolkvoxApiFuente.candado(token)`).
- Produces:
  - `sealed interface ResultadoEnvio { record Confirmado(int registros); record Rechazado(String motivo); record Incierto(String motivo); }`
  - `ResultadoEnvio agregar(String servidor, String token, FormatoBase f, String campaignId, List<ObjectNode> registros)` — POST `campaign.php?api=add_record&type_campaign=predictive|preview&campaign_id=ID` (+ `&campaign_status=stop` en predictiva).
  - `ResultadoEnvio remarcar(String servidor, String token, String campaignId, String codMachine)` — PUT `campaign.php?api=recall_records&campaign_id=ID`, body `{"field":"Cod_Machine","value":X}`; `Confirmado.registros` = `affected_records`.
  - Reglas: HTTP 200 con `total_registers`/`affected_records` legible → Confirmado; HTTP 4xx/5xx o JSON con `error` no vacío → Rechazado; timeout, conexión cortada o 200 ilegible → Incierto.
- [ ] **Step 1:** Tests: confirmado (lee `total_registers` como texto "3"); predictiva lleva `campaign_status=stop` y preview no; 429 → Rechazado; servidor que no responde en el timeout → Incierto; remarcar envía el body exacto y lee `affected_records`.
- [ ] **Step 2–4:** FAIL → implementar → PASS.
- [ ] **Step 5:** Commit "Cliente de Wolkvox para cargar y remarcar".

### Task 4: Motor de cargue por operación

**Files:**
- Create: `src/main/java/com/covinoc/wolkvox/cargue/MotorCargue.java`, `cargue/Pausa.java`, `cargue/ServicioCargue.java`
- Test: `src/test/java/com/covinoc/wolkvox/cargue/MotorCargueTest.java`

**Interfaces:**
- Consumes: Task 1 (`ValidadorBase`), Task 2 (`FilaBitacora`, `AjustesBitacora`), Task 3 (`ClienteCargueWolkvox`).
- Produces:
  - `interface Pausa { void esperar(Duration d) throws InterruptedException; }` (en pruebas, no duerme y anota las pausas).
  - `record SolicitudCargue(String archivo, long campanaId, String horaInicio, String horaFinal)`.
  - `ServicioCargue.bases(long operacionId) -> List<VistaBase>` (archivo, registros, problemas, troncal, cargable) leyendo `operacion.carpetaBases` (solo `*.csv` del primer nivel).
  - `ServicioCargue.cargar(long operacionId, List<SolicitudCargue>) -> List<Long>` (ids de filas): revalida, crea/une filas (misma campaña el mismo día → suma y nombre "A + B"), marca la campaña activa hoy y encola.
  - `MotorCargue`: un hilo virtual por operación, una cola; por bloque: `agregar` → Confirmado: suma registros, `bloques_confirmados++`, pausa `pausaSegundos`; Rechazado: pausa 60 s y reintenta hasta 3 veces, luego ERROR; Incierto: REVISAR sin reintento. Al terminar: CARGADA.
  - Al iniciar la app (`@Observes StartupEvent`): filas en EN_COLA/CARGANDO → REVISAR con mensaje "La app se cerró durante el cargue" (Review Focus 4).
  - ESTRATEGIA MARCACION al crear la fila: PREVIEW si la campaña es preview; BLASTER si el nombre de lista contiene "BLASTER" (sin distinguir mayúsculas); si no, `campana.tipoMarcacion`.
- [ ] **Step 1:** Tests (cliente falso): 25.000 filas → 3 envíos, 2 pausas de 30 s, registros 25.000, CARGADA; rechazo-rechazo-confirmado → CARGADA con 2 pausas de 60 s; Incierto en el 2º bloque → REVISAR, `bloques_confirmados==1`, sin reenvío; base no cargable → no se envía nada; dos bases a la misma campaña → una fila, nombre "A + B"; reinicio con fila CARGANDO → REVISAR; BLASTER por nombre.
- [ ] **Step 2–4:** FAIL → implementar → PASS.
- [ ] **Step 5:** Commit "Motor de cargue en bloques con pausa y reintentos".

### Task 5: Remarcar

**Files:**
- Create: `src/main/java/com/covinoc/wolkvox/cargue/ServicioRemarcar.java`
- Test: `src/test/java/com/covinoc/wolkvox/cargue/ServicioRemarcarTest.java`

**Interfaces:**
- Consumes: Task 3 `remarcar`, Task 4 `Pausa`, Task 2 `FilaBitacora`.
- Produces: `ServicioRemarcar.remarcar(long operacionId, long campanaId) -> Resultado(int remarcados, List<String> fallidos)` (solo predictivas; preview → `ValidacionException`); `ServicioRemarcar.sumarUna(long operacionId, long campanaId)` (+1 manual, para preview). Ambos suman 1 a `remarcaciones` de la fila del día de esa campaña (si no hay fila, error "La campaña no tiene base cargada hoy").
- [ ] **Step 1:** Tests: 8 PUT en el orden de Global Constraints con 7 pausas; suma `affected_records`; uno Rechazado → sigue con los demás y lo reporta en `fallidos`; contador +1; preview rechazado con mensaje.
- [ ] **Step 2–4:** FAIL → implementar → PASS. **Step 5:** Commit "Remarcar no contactados".

### Task 6: Excel de la bitácora y emparejado

**Files:**
- Create: `src/main/java/com/covinoc/wolkvox/bitacora/ExcelBitacora.java`, `bitacora/BitacoraManual.java`, `bitacora/EscritorBitacora.java`
- Test: `src/test/java/com/covinoc/wolkvox/bitacora/ExcelBitacoraTest.java`

**Interfaces:**
- Consumes: Task 2.
- Produces:
  - `record FilaExcel(List<String> valores)` en el orden del encabezado (Global Constraints); `FilaExcel.clave()` = FECHA|ID_CAMPAÑA|NOMBRE DE LISTA normalizados.
  - `BitacoraManual.leer(Path xlsx) -> List<FilaExcel>`: primera hoja; ubica la fila de encabezado comparando títulos normalizados (sin tildes, espacios recortados); ignora filas en blanco; fechas numéricas de Excel → `dd/MM/yyyy`; columnas que falten quedan vacías (Review Focus 5). Abre en modo solo lectura (copia a temporal antes de abrir).
  - `ExcelBitacora.escribir(List<FilaExcel>, Path destino)`: tabla de Excel con filtros, encabezado fijo; `% GESTIÓN` como porcentaje.
  - `EscritorBitacora.escribirApp()` y `EscritorBitacora.emparejar()`: arma en la carpeta `datos/` y reemplaza en `carpeta_salida` con `Files.move(..., REPLACE_EXISTING)` (copia + reemplazo si cambia de unidad); si falla por bloqueo, `pendiente_escribir=true` y log "Bitácora pendiente de escribir: <archivo> está abierto". `@Scheduled(every="2m")` reintenta si `pendiente_escribir`; `@Scheduled(every="30m")` empareja. Consolidada = manual + app, quitando de la manual las filas cuya `clave()` exista en la app, orden FECHA y HORA INICIO.
  - Filas de la app → `FilaExcel`: FECHA `dd/MM/yyyy`, HORA `h:AM/PM` como la bitácora ("10:AM", "5:PM") si la hora es en punto, si no "10:30AM"; ESTRATEGIA "NUEVA"; JEFE ""; % GESTIÓN vacío si no hay gestionado; DESCARGA INFORME: valor guardado, o "PDT" si pasó la hora final y no hay valor, o "" antes.
- [ ] **Step 1:** Tests: escribe y relee el encabezado exacto; manual con filas en blanco, encabezado con espacios y fecha numérica → filas correctas; duplicado manual/app → queda la de la app; destino bloqueado (simulado con un escritor que lanza `FileSystemException`) → `pendiente_escribir` y el siguiente intento escribe; PDT tras la hora final.
- [ ] **Step 2–4:** FAIL → implementar → PASS. **Step 5:** Commit "Bitácora en Excel y emparejado con la manual".

### Task 7: Cierre del día (gestionado + exporte)

**Files:**
- Create: `src/main/java/com/covinoc/wolkvox/bitacora/CierreDia.java`
- Modify: `exportes/ServicioExportes.java` (método `guardarEnCarpeta`)
- Test: `src/test/java/com/covinoc/wolkvox/bitacora/CierreDiaTest.java` (@QuarkusTest con Wolkvox falso, como `ExportesTest`)

**Interfaces:**
- Consumes: `ServicioExportes.generar` (refactor: recibe un `Consumer<Path>` que ve el JSON antes de borrarlo), `ConteoAvance.contar(...)`, Task 2, Task 6 `escribirApp()`.
- Produces:
  - `ServicioExportes.guardarEnCarpeta(long operacionId, long campanaId, Path carpeta, Consumer<Path> conJson) -> String nombreArchivo` (una sola descarga; registra en el historial de exportes con usuario "automático" o el usuario).
  - `CierreDia.cerrar(List<Long> campanaIds) -> List<Resultado(long campanaId, Integer gestionados, String archivo, String error)>`: por campaña, `guardarEnCarpeta` + `contar(...).gestionados()` → `total_gestionado`, `descarga_informe` OK; error → ERROR con mensaje. Sin carpeta de exportes configurada → error claro antes de consultar.
  - `@Scheduled(every="60s")` `revisarEn(LocalDateTime)`: a partir de 17:00, campañas activas hoy cuya hora final (máx. de sus filas) ya pasó y sin `descarga_informe` → `cerrar`. Una vez por campaña por día.
- [ ] **Step 1:** Tests: a las 16:59 no hace nada; a las 17:00 cierra la campaña con hora final 17:00 y no la de 19:00; a las 19:00 cierra la de 19:00; el exporte queda en la carpeta con el nombre de `NombreExporte` y `total_gestionado` correcto; una sola llamada a `campaign_15` por campaña (contador en el servidor falso); Wolkvox caído → ERROR y no reintenta solo ese día.
- [ ] **Step 2–4:** FAIL → implementar → PASS. **Step 5:** Commit "Cierre del día: gestionado y exporte en una consulta".

### Task 8: API

**Files:**
- Create: `api/CargueRecurso.java` (`/api/operaciones/{id}/cargue`), `api/BitacoraRecurso.java` (`/api/bitacora`), `api/CarpetasRecurso.java` (`/api/carpetas`)
- Test: `src/test/java/com/covinoc/wolkvox/api/CargueTest.java` (@QuarkusTest, flujo completo con Wolkvox falso)

**Interfaces:**
- Consumes: Tasks 4–7.
- Produces (JSON, CSRF `X-Requested-With` como el resto):
  - `GET  /operaciones/{id}/cargue` → `{carpeta, bases:[VistaBase], filasHoy:[...]}`; `PUT /operaciones/{id}/cargue/carpeta {carpeta}`; `POST /operaciones/{id}/cargue {bases:[SolicitudCargue]}`.
  - `PUT /operaciones/{id}/campanas/{campanaId}/marcacion {tipo}`; `PUT .../activa {activa}`.
  - `GET /bitacora?fecha=yyyy-MM-dd` → filas + observaciones + estado de archivos (`ultimoEmparejado`, `pendienteEscribir`); `PUT /bitacora/observacion {campanaId, texto}`; `POST /bitacora/cierre {campanas:[ids]}` (vacío = todas las activas); `POST /bitacora/emparejar`; `POST /bitacora/remarcar {campanaId}`; `POST /bitacora/remarcacion-manual {campanaId}`.
  - `GET/PUT /bitacora/ajustes {rutaManual, carpetaSalida, carpetaExportes, pausaSegundos}` (pausa entre 5 y 300; rutas deben existir).
  - `GET /carpetas?ruta=` → `{ruta, padre, carpetas:[{nombre, ruta}], archivos:[xlsx|csv]}`; sin ruta → unidades/raíces y la carpeta de usuario. Solo lista; nunca lee contenido.
  - Auditoría: "cargue", "remarcar", "cierre-dia", "ajustes-bitacora" (sin datos de clientes).
- [ ] **Step 1:** Test de flujo: configurar carpeta con 2 csv inventados (uno malo) → GET muestra 1 cargable y 1 con problemas; POST carga el bueno → fila CARGADA; remarcar → 8 PUT; cierre → exporte en carpeta y gestionado; ajustes inválidos → 400.
- [ ] **Step 2–4:** FAIL → implementar → PASS. **Step 5:** Commit "API del cargue y la bitácora".

### Task 9: Pantallas

**Files:**
- Modify: `src/main/webui/src/paginas/operacion/Cargue.tsx` (reemplaza el aviso de pausa), `paginas/Configuracion.tsx` (sección "Bitácora y cargue"), `paginas/operacion/Campanas.tsx` (selector tipo de marcación en predictivas y "activa hoy"), `rutas.tsx` (ruta `bitacora`), menú superior (enlace "Bitácora"), `api/tipos.ts`
- Create: `src/main/webui/src/componentes/ExploradorCarpetas.tsx`, `src/main/webui/src/paginas/Bitacora.tsx`

**Interfaces:**
- Consumes: Task 8.
- Produces:
  - `ExploradorCarpetas({valor, onElegir, archivos?: 'xlsx'})`: modal que navega `GET /carpetas`.
  - Cargue: carpeta (con explorador), tabla de bases (archivo, registros, troncal, estado ✓ / lista de problemas con línea), por fila: casilla, campaña (Select de las campañas de la operación, preview/predictiva según encabezado), hora inicio y final (TimeInput); botón "Cargar seleccionadas"; abajo "Hoy en esta operación" con estado, `bloque n de m` y refresco cada 5 s mientras haya EN_COLA/CARGANDO.
  - Bitácora: fecha, tabla con las columnas del Excel + estado del cargue; casillas para seleccionar; botones "Cierre: todas / seleccionadas" y por fila "Cierre", "Remarcar" (predictiva) o "+1 remarcación" (preview); cuadro de observaciones por campaña (guarda al salir del campo); estado de archivos ("Emparejado hace X min", "Pendiente de escribir") y "Emparejar ahora".
- [ ] **Step 1:** `npx tsc -b`, `npm test`, `npm run build` → OK (sin `style` en línea: CSP).
- [ ] **Step 2:** Recorrido Playwright con la app y Wolkvox falso (datos inventados): configurar ajustes y carpeta, ver base mala con motivo, cargar la buena, ver CARGADA, remarcar, cierre, emparejar; sin errores de consola. Capturas en el scratchpad.
- [ ] **Step 3:** Commit "Pantallas de cargue y bitácora" (incluye `META-INF/resources` compilado).

### Task 10: Versión, documentación y verificación completa

**Files:**
- Modify: `pom.xml`, `ejecutar.bat`, `README.md` (sección "Cargue de listas y bitácora": formato, validaciones, cierre 17:00, archivos), `src/main/webui/package.json`
- [ ] **Step 1:** Versión 4.9.0 en los cuatro archivos.
- [ ] **Step 2:** `mvn -B clean package` → BUILD SUCCESS, todas las pruebas en verde.
- [ ] **Step 3:** Commit "Versión 4.9.0: cargue de listas y bitácora" y push a `claude/bold-rubin-iykeja`. Preguntar antes de pasar a main.
