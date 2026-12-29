# Covinoc Wolkvox Manager

Aplicación web para vigilar en tiempo real los tiempos de los agentes de **varias operaciones**
de Wolkvox. Cada operación (campaña) tiene su propio servidor y token de Wolkvox, su **planta
activa de la campaña** (agente → coordinador y skills), las **skills** que se reportan, sus reglas
de tiempo, **3 perfiles de alertas** y su canal de Teams. Cuando un agente de una skill
seleccionada excede un tiempo, la alerta se suma al **acumulado del día** (Excel con todas las
alertas del día) y se envía una tarjeta a Teams **etiquetando solo a su coordinador**.

Todo se maneja desde la página: no hay que tocar archivos ni saber programar.

---

## Cómo abrirla

Requisitos: Java 21 y Maven (no hace falta Node: la página ya viene compilada en el proyecto).

1. Doble clic en **`ejecutar.bat`** (la primera vez compila la aplicación).
2. Se abre sola en el navegador: **http://localhost:8080**

Antes de abrirla, crea el archivo **`.env`** (puedes copiar `.env.example`) con el **usuario
maestro**: `ALERTAS_ADMIN_USUARIO` y `ALERTAS_ADMIN_CLAVE`. Con él entras a la página y creas los
demás usuarios en **Usuarios** (quedan en `datos/usuarios.json`, con la clave cifrada; no se usa
ningún motor de base de datos para ellos). Cada usuario nuevo recibe una clave temporal y debe
cambiarla al entrar.

La primera vez también se agrega al **`.env`** la clave maestra que cifra los tokens.
**Haz una copia de seguridad de ese archivo**: sin él no se pueden leer los tokens guardados.
Los datos quedan en la carpeta `datos/` (base de datos local).

## Uso

La página de inicio muestra las operaciones en cuadros pequeños, separados por división (Asset,
Activity y SEP), con un buscador y un filtro por división. Cada cuadro dice cómo van las alertas,
los exportes y los cargues de hoy; un clic lo abre. Dentro de una operación el menú lateral tiene
cinco apartados: **Campañas y exportes**, **Cargue de listas**, **Avance preview**, **Alertas**
(con las pestañas *Envío y tarjeta*, *Planta y skills*, *Reglas y perfiles* y *Seguimiento del día*)
y **Datos de la operación**.

| Quiero… | Dónde |
|---|---|
| Crear una operación | **+ Nueva operación**: división (ASSET, ACTIVITY o SEP), nombre, servidor y token de Wolkvox, enlace de Teams. El botón *Probar conexión* verifica el token antes de guardar. |
| Poner el correo de cada coordinador | **Configuración** > *Coordinadores*: salen de las tablas de las 3 divisiones; el correo queda en `datos/coordinadores.xlsx`, que también puedes abrir y corregir (ciérralo antes de guardar desde la página). |
| Ver las alertas de toda una división | **Configuración** > *Reportes por división*: totales por campaña, coordinador, estado y día, y Excel. |
| Agentes de la campaña (planta activa) | Se leen de la tabla de su división en la base analítica, filtrada por su **vehículo** (solo lectura). ASSET trae la extensión de Wolkvox; ACTIVITY y SEP se cruzan por documento con Wolkvox. Como respaldo, en Operación → **Alertas** → *Planta y skills* se puede subir un Excel. |
| Elegir qué skills se reportan (filtro principal) | Operación → **Alertas** → *Planta y skills*: marcar una o varias. Se puede escribir una skill para buscarla en la planta y en Wolkvox, o consultar en Wolkvox las skills de todos los agentes. |
| Cambiar rápido de configuración | Operación → **Alertas** → *Reglas y perfiles*: 3 perfiles fijos por operación. Cada uno guarda reglas, skills y envío a Teams; *Aplicar* lo activa. |
| Ver todas las alertas del día | Operación → **Alertas** → *Seguimiento del día* → *Alertas del día*: totales por skill y Excel del día. |
| Crear usuarios | Menú de la sesión (arriba a la derecha) → **Usuarios** (solo el usuario maestro del `.env`). |
| Modo claro u oscuro, cerrar sesión | Botón sol/luna y menú de la sesión (barra superior), o **Configuración**. |
| Definir los tiempos límite (alertas) | Operación → **Alertas** → *Reglas y perfiles*: tabla de estados y minutos. Los estados que llegan de Wolkvox aparecen para agregarlos con un clic. También se puede exportar/importar en Excel. |
| Personalizar la tarjeta de Teams | Operación → **Alertas** → *Envío y tarjeta*: editor visual con vista previa en vivo, o modo avanzado (JSON). *Enviar prueba* la manda al canal. |
| Generar un reporte ya | Operación → **Alertas** → *Seguimiento del día* → *Reporte manual*. |
| Ver reportes anteriores y su Excel | Operación → **Alertas** → *Seguimiento del día* → *Historial*. |
| Encender / apagar los automáticos | Operación → **Alertas** → *Envío y tarjeta*. |

### Reportes automáticos en horas fijas

Caen en múltiplos de la periodicidad desde la medianoche: con 15 minutos, a las :00, :15, :30
y :45. Un reporte manual **no** mueve la programación (uno manual a las 3:02 no cambia el de las 3:15).

### Editor de la tarjeta

- **Visual**: título, color, subtítulo, mensaje, agrupar por coordinador, columnas (mostrar,
  renombrar, ordenar), máximo de filas y pie. Las variables se insertan con un clic: `{operacion}`,
  `{total_alertas}`, `{fecha}`, `{hora}`, `{coordinador}`…
- **Avanzado**: JSON de Adaptive Card con la sintaxis de plantillas de Microsoft
  (`${variable}`, `"$data": "${grupos}"`, `"$when": "${hay_mas}"`), compatible con el
  [Adaptive Cards Designer](https://adaptivecards.io/designer). *Generar desde el modo visual*
  da un punto de partida.
- La vista previa la arma el servidor con el mismo código del envío real: lo que ves es lo que llega.

## Campañas y exportes

En cada operación, la pestaña **Campañas y exportes**:

- **Agregar campañas**: eligiéndolas de la lista que Wolkvox tiene para el token de la operación
  (`information.php?api=campaigns`) o escribiendo su ID. Solo se guardan si Wolkvox las reconoce.
  Quitar una campaña no cambia nada en Wolkvox.
- **Exportar**: pide a Wolkvox todos los registros (`campaign.php?api=campaign_15`) y descarga un Excel
  con el nombre `<ID campaña>-<tipo>-<nombre campaña>-<ddMMaaaa>.xlsx`
  (ej. `1021-preview-Cobranza Norte-20122026.xlsx`; las predictivas llevan `predictive`).
- **Exportar todas**: lo mismo para todas las campañas, una tras otra, en un `.zip`; si una falla se
  entregan las demás y se muestra cuál falló y por qué.
- **Encabezado**: las campañas **preview** salen con 46 columnas (de NOMBRE a OTROSTEL, AGENTE,
  RESULTADOREG, FECHAFINREG, LLAMADAS, IDCALL, FECHAPROXIMARELLAMADA, COD01, DESC1, COD02, DESC2,
  RELLAMADAS y COMENTARIOSACUMULADOS); FECHAPROXIMARELLAMADA lleva el dato `recall` y RELLAMADAS el
  dato `recall_count`. Las **predictivas** salen con las 51 columnas (con EMAIL, RECALL-INFO,
  DATE_RECALL, COUNT_RECALL, TEL_RECALL, LAST_DIAL_TEL y HISTORY_TEL).
- **DESC1 y DESC2**: si el registro no trae la descripción del código, se toma de los códigos de
  actividad de la operación en Wolkvox (`information.php?api=activity_codes`): DESC1 con los del grupo 1
  y DESC2 con los del grupo 2. Se consultan una vez al día por operación (con el primer exporte del día)
  y esa lista sirve para todos los exportes de ese día. Si Wolkvox no responde se usa la última lista
  que se tenga, o el archivo de respaldo `src/main/resources/codigos-actividad.csv`, y se reintenta en
  15 minutos. Un código que no esté en Wolkvox también se busca en ese archivo.
- Si Wolkvox informa un total distinto a los registros recibidos, o llega al tope de 60.000, avisa que
  el exporte puede estar incompleto.
- Muestra qué campañas ya se exportaron hoy (hora, usuario y registros). Cada exporte queda en
  `logs/auditoria.log`. El archivo solo queda en el equipo de quien lo descarga: la aplicación no
  guarda copia.

## Avance preview

En cada operación, **Avance preview** muestra cuánto ha gestionado cada agente en las campañas preview,
a partir del mismo exporte (`campaign_15`), cruzado con la planta activa (nombre y coordinador por
`agent_id`):

- **Gestionado**: el registro tiene código de gestión (`cod_act` o `result` distinto de `CLEAN`).
- **Base asignada** (cada agente tiene sus registros): por agente salen CARGADOS, PENDIENTE,
  GESTIONADOS y %. **Base free** (cualquier agente toma cualquier registro): por agente salen solo
  GESTIONADOS y su parte del total. Cada campaña puede marcarse como asignada o free, o dejar que se
  detecte sola: es asignada si hay registros sin gestionar (`CLEAN`) que ya traen agente.
- **Excel** (de una campaña o del avance general de las campañas marcadas) con el resumen por asesor:
  - Hojas **Asignadas** y **Free**: arriba el resumen por coordinador (una columna por campaña de ese
    tipo y el total, con escala de color; en asignadas el % = gestionados / clientes, en free los
    gestionados) y abajo una tabla con filtros con una fila por agente en cada campaña (ID, AGENTE,
    COORD, CAMPAÑA, CLIENTES, GESTIONADOS, % DE GESTIÓN con barra de datos, SIN GESTIONAR; en free
    GESTIONADOS y % DEL TOTAL de esa campaña).
  - Hojas **Por coordinador** y **Campañas**.
  - Valores ya calculados: sin fórmulas ni macros. Solo queda en el equipo de quien lo descarga.
- **Teams**: de fábrica, campañas y coordinadores (el detalle por asesor va en el Excel; las tablas
  de asesores se pueden volver a mostrar en el editor del mensaje). Va en una tarjeta (Adaptive Card con `Table`), con el % en rojo, amarillo o
  verde. Si no cabe en una tarjeta se envía en varias ("parte 1 de N"). Puede enviarse a mano o
  automáticamente cada cierto tiempo (mínimo 15 minutos) dentro de un horario, al enlace de las
  alertas o a uno propio. Funciona aunque las alertas estén apagadas.
- No se guardan datos de clientes: el exporte se borra en cuanto se cuenta.

## Cargue de listas y bitácora

**Cargue de listas** (en cada operación) lee todas las bases `.csv` de la carpeta de bases de la
operación (se escoge con **Examinar**) y las revisa antes de dejarlas cargar:

- Separador `;` sin espacios a los lados ni comillas, el mismo número de campos en cada línea y el
  encabezado exacto: predictiva (36 columnas, termina en `email;recall`) o preview (35, termina en
  `tel_extra;agent`). Se aceptan UTF-8 (con o sin BOM), Windows-1252 y saltos de línea de Windows.
- **Troncal**: el número son los últimos 10 dígitos y el prefijo lo que va antes. Con un solo
  prefijo se carga y se anota en la bitácora; con dos o más, o con números sin prefijo, no se carga.
- Cada base va a la campaña que escoja quien carga, con su horario de marcación. Se envía en bloques
  de 10.000 con una pausa entre bloques (30 s por defecto); las predictivas siempre con
  `campaign_status=stop`. Si Wolkvox rechaza un bloque, se espera 60 s y se reintenta hasta 3
  veces. Si no se sabe si Wolkvox lo recibió (sin respuesta a tiempo), la base queda en **Revisar** y
  no se reintenta, para no duplicar registros. Si la app se cierra a mitad de un cargue, al abrirla
  queda en Revisar.

**Bitácora** (menú superior, una para todas las operaciones):

- Una fila por campaña por día (dos bases a la misma campaña suman registros: "A + B").
  ESTRATEGIA = NUEVA; ESTRATEGIA MARCACION = PREVIEW, BLASTER si el nombre de la lista lo dice, o el
  tipo configurado en Campañas (PREDICTIVA, ROBOT o BLASTER).
- **Remarcar** (predictivas): vuelve a dejar para marcar NO-ANSWER, ANSWER-MACHINE, BUSY, ABANDON,
  FAILED, CONGESTION, UNKNOWN y NA, con la pausa entre cada uno, y suma 1 a REMARCACIONES. En preview,
  **+1 remarcación** después de remarcar en Wolkvox. Observaciones por campaña.
- **Cierre del día**: a las 5 p. m. (o a la hora final de la campaña si es más tarde) para las
  campañas activas hoy (las cargadas por la app y las marcadas en Campañas); también a mano (todas,
  una o seleccionadas). Una sola consulta a Wolkvox por campaña da el TOTAL GESTIONADO y el exporte
  en Excel, que se guarda en la carpeta de exportes de este computador. DESCARGA INFORME queda OK,
  ERROR o PDT (pasó la hora final sin descarga).
- **Archivos** (en la carpeta de salida, la sincronizada con OneDrive): `Bitacora-app.xlsx` se
  reescribe tras cada cambio y `Bitacora-consolidada.xlsx` (manual + app, sin repetidos: gana la fila
  de la app) cada 30 minutos o con **Emparejar ahora**. Se arman fuera de OneDrive y reemplazan al
  anterior de una vez. Si el archivo está abierto, queda "pendiente de escribir" y se reintenta cada
  2 minutos. La bitácora manual solo se lee; nunca se modifica.
- Rutas y pausa en **Configuración → Bitácora y cargue**.

## Seguridad

- **Tokens y enlaces de Teams cifrados** (AES-256-GCM) en la base de datos. La página nunca los
  recibe completos: solo los últimos 4 caracteres del token y el dominio del enlace.
- La clave maestra está **fuera de la base de datos** (`ALERTAS_CLAVE_MAESTRA`, en `.env` o en el gestor de secretos de la nube).
- El servidor **solo se conecta** a `wv{servidor}.wolkvox.com` (el servidor solo admite letras,
  números y guiones) y a enlaces https de Teams/Power Automate. Así nadie puede usar la aplicación
  para hacer peticiones a direcciones internas.
- Por defecto **solo se abre desde este equipo** (escucha en 127.0.0.1).
- Protección contra peticiones de otros sitios (cabecera obligatoria), cabeceras de seguridad
  (CSP, X-Frame-Options…), validación de todos los datos, límite de 10 MB en archivos.
- Los errores inesperados no muestran detalles técnicos: dan un código para buscar en
  `logs/covinoc-wolkvox-manager.log`. El token y el enlace de Teams nunca se escriben en el log.
- Varios servidores a la vez (nube): cada turno automático se reserva en la base de datos, así un
  reporte nunca se hace dos veces.

- **Inicio de sesión local** (siempre activo): usuario maestro en el `.env`, usuarios en
  `datos/usuarios.json` con clave PBKDF2-SHA256 (210.000 iteraciones). La sesión va en una cookie
  cifrada (AES-GCM), `HttpOnly` y `SameSite=Strict`, que vence a las 10 horas y deja de servir si
  el usuario cambia de clave o lo desactivan. Tras 5 intentos fallidos el usuario se bloquea 10 minutos.
- **Logs**: `logs/covinoc-wolkvox-manager.log` (todo, rotación diaria), `logs/errores.log` (solo avisos y
  errores) y `logs/auditoria.log`. Las líneas de un reporte llevan el nombre de la operación.
- **Auditoría**: cada cambio (inicios de sesión, usuarios, operaciones, reglas, planta activa,
  skills, perfiles, tarjeta, reportes manuales, pruebas de Teams) queda en `logs/auditoria.log` con el correo de quien lo hizo (categoría `auditoria`),
  y la página muestra quién hizo el último cambio y quién pidió cada reporte.

## Inicio de sesión con Microsoft (a futuro)

Por ahora solo existe el inicio de sesión local. El acceso con las cuentas de Microsoft de la
empresa (Entra ID) está planeado para cuando la aplicación esté consolidada y desplegada; ver la
documentación del proyecto en `docs/`.

## Despliegue en la nube

Se compila con PostgreSQL y se configura con variables de entorno:

```
mvn package -Dquarkus.profile=nube
```

| Variable | Para qué |
|---|---|
| `DB_URL`, `DB_USUARIO`, `DB_CLAVE` | Base de datos PostgreSQL (ej. `jdbc:postgresql://host:5432/alertas`) |
| `ALERTAS_CLAVE_MAESTRA` | Clave AES-256 en base64. Obligatoria en la nube. Debe ser la misma que la del `.env` local si se migran datos. |
| `ALERTAS_ADMIN_USUARIO`, `ALERTAS_ADMIN_CLAVE` | Usuario maestro del inicio de sesión local |
| `HTTP_HOST=0.0.0.0` | Para aceptar conexiones del balanceador |
| `ALERTAS_ZONA_HORARIA` | Por defecto `America/Bogota` |

- Pon la aplicación detrás de **HTTPS** (lo da el servicio de la nube o un proxy). En el perfil
  `nube` ya se leen las cabeceras `X-Forwarded-*` del proxy.
- Salud para el balanceador (no exige sesión): `/q/health`.

---

## Para desarrolladores

```
mvn quarkus:dev     modo desarrollo (recarga en caliente del Java; sirve la página ya compilada)
mvn test            pruebas (unitarias + flujo completo con Wolkvox y Teams simulados)
mvn package         genera target/covinoc-wolkvox-manager-4.10.0-runner.jar (solo Java y Maven)
```

Paquetes (`src/main/java/com/covinoc/wolkvox/`):

```
api/            Endpoints REST (/api/...) y manejo de errores
operacion/      Crear/editar operaciones, validación, prueba de conexión
reglas/         Reglas de tiempo: evaluación, Excel de importar/exportar
planta/         Planta activa: Excel subido o Postgres (PlantaBaseDatos), cruce agente -> coordinador/skills
skills/         Skills: consulta a Wolkvox, filtro principal de las alertas
perfiles/       Los 3 perfiles de alertas de cada operación
tarjeta/        Plantilla de la tarjeta, motor de plantillas, editor visual -> Adaptive Card
reporte/        Ejecución de un reporte completo, acumulado del día, historial y Excel
programador/    Reportes automáticos en horas fijas (Turnos)
notificacion/   Canales de alerta (hoy Teams) — FabricaNotificadores
fuente/         Cliente de la API de Wolkvox
seguridad/      Cifrado, validación de destinos, anti-CSRF, auditoría, usuarios y sesión local
persistencia/   Entidades (H2 local / PostgreSQL nube); migraciones en resources/db/migration
config/, excel/, dominio/, error/, util/
```

Página web: el código está en `src/main/webui/` (React 19 + TypeScript + Mantine, compilada con
Vite). La versión compilada se guarda en `src/main/resources/META-INF/resources/` y entra al `.jar`
como archivos normales, así que **el equipo que compila el `.jar` no necesita Node ni acceso a npm**.

Para cambiar la página hace falta un equipo con Node 22 y acceso al registro de npm:

```
cd src/main/webui
npm ci              instala las librerías (una vez)
npm run dev         página en http://localhost:5173 con recarga en vivo; las llamadas a /api
                    van a la aplicación en el puerto 8080 (mvn quarkus:dev en otra ventana)
npm test            pruebas de la página (vitest)
npm run build       revisa los tipos y deja la página compilada en META-INF/resources
```

**Siempre** ejecutar `npm test` y `npm run build` y subir los archivos de `META-INF/resources`
junto con el cambio: si no, el `.jar` sigue saliendo con la página anterior.

```
src/main.tsx, login.tsx     entradas de la página principal y del inicio de sesión
src/rutas.tsx               rutas (#/operacion/:id/campanas, /exportes, /avance, /alertas/..., /datos)
src/api/                    cliente HTTP (sesión, anti-CSRF) y tipos de las respuestas
src/paginas/                pantallas; paginas/operacion/ tiene los apartados de cada operación
src/componentes/            piezas comunes (tablas, avisos, vista previa de Teams)
src/pruebas/                pruebas con vitest (cd src/main/webui && npm test)
```

La página respeta la política de seguridad estricta (`script-src 'self'; style-src 'self'`): los
estilos del tema se generan al compilar, así que no se deben usar componentes que inyecten
`<style>` en tiempo de ejecución (por ejemplo AppShell de Mantine).

**Para integrar con los sistemas de la empresa**: otro canal de alertas = implementar `Notificador`
y agregarlo en `FabricaNotificadores`; planta activa desde la base analítica = configurar `ALERTAS_PLANTA_BD_URL/_USUARIO/_CLAVE` en el
`.env` (solo lectura; se leen DOCUMENTO, NOMBRE ASESOR, COORDINADOR, VEHICULO, ESTADO y, en ASSET,
EXTENSIÓN WOLKVOX) y, para ACTIVITY y SEP, `ALERTAS_WOLKVOX_URL_INFO_AGENTES` (cruce por documento).
Solo se notifica en Teams a quien está en la planta activa; los demás conectados salen en las
advertencias del reporte.
