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

Requisitos: Java 21 y Maven.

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

| Quiero… | Dónde |
|---|---|
| Crear una operación | **+ Nueva operación**: división (ASSET, ACTIVITY o SEP), nombre, servidor y token de Wolkvox, enlace de Teams. El botón *Probar conexión* verifica el token antes de guardar. |
| Poner el correo de cada coordinador | **Configuración** > *Coordinadores*: salen de las tablas de las 3 divisiones; el correo queda en `datos/coordinadores.xlsx`, que también puedes abrir y corregir (ciérralo antes de guardar desde la página). |
| Ver las alertas de toda una división | **Configuración** > *Reportes por división*: totales por campaña, coordinador, estado y día, y Excel. |
| Agentes de la campaña (planta activa) | Se leen de la tabla de su división en la base analítica, filtrada por su **vehículo** (solo lectura). ASSET trae la extensión de Wolkvox; ACTIVITY y SEP se cruzan por documento con Wolkvox. Como respaldo, en Operación → **Planta activa** se puede subir un Excel. |
| Elegir qué skills se reportan (filtro principal) | Operación → **Skills**: marcar una o varias. Se puede escribir una skill para buscarla en la planta y en Wolkvox, o consultar en Wolkvox las skills de todos los agentes. |
| Cambiar rápido de configuración | Operación → **Perfiles**: 3 perfiles fijos por operación. Cada uno guarda reglas, skills y envío a Teams; *Aplicar* lo activa. |
| Ver todas las alertas del día | Operación → **Reportes** → *Alertas del día*: totales por skill y Excel del día. |
| Crear usuarios | **Usuarios** (barra superior, solo administradores). |
| Modo claro u oscuro, cerrar sesión | **Configuración** (barra superior). |
| Definir los tiempos límite (alertas) | Operación → **Reglas**: tabla de estados y minutos. Los estados que llegan de Wolkvox aparecen para agregarlos con un clic. También se puede exportar/importar en Excel. |
| Personalizar la tarjeta de Teams | Operación → **Tarjeta de Teams**: editor visual con vista previa en vivo, o modo avanzado (JSON). *Enviar prueba* la manda al canal. |
| Generar un reporte ya | Botón **Generar reporte ahora** (en la lista o en la pestaña Reportes). |
| Ver reportes anteriores y su Excel | Operación → **Reportes**. |
| Encender / apagar los automáticos | Botón **Activar reportes automáticos** de la operación. |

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

- **Inicio de sesión local** (por defecto): usuario maestro en el `.env`, usuarios en
  `datos/usuarios.json` con clave PBKDF2-SHA256 (210.000 iteraciones). La sesión va en una cookie
  cifrada (AES-GCM), `HttpOnly` y `SameSite=Strict`, que vence a las 10 horas y deja de servir si
  el usuario cambia de clave o lo desactivan. Tras 5 intentos fallidos el usuario se bloquea 10 minutos.
- **Inicio de sesión con las cuentas de Microsoft de la empresa** (Entra ID, OpenID Connect). En la
  nube es obligatorio: sin sesión no se puede abrir ni la página ni la API (solo `/q/health`).
  La sesión va en una cookie cifrada, `HttpOnly` y `SameSite=Lax`.
- **Logs**: `logs/covinoc-wolkvox-manager.log` (todo, rotación diaria), `logs/errores.log` (solo avisos y
  errores) y `logs/auditoria.log`. Las líneas de un reporte llevan el nombre de la operación.
- **Auditoría**: cada cambio (inicios de sesión, usuarios, operaciones, reglas, planta activa,
  skills, perfiles, tarjeta, reportes manuales, pruebas de Teams) queda en `logs/auditoria.log` con el correo de quien lo hizo (categoría `auditoria`),
  y la página muestra quién hizo el último cambio y quién pidió cada reporte.

## Inicio de sesión con Microsoft (Entra ID)

En local está apagado (solo se abre desde tu equipo). En la nube (`-Dquarkus.profile=nube`) está
encendido siempre y la aplicación **no arranca** si faltan sus datos.

### 1. Registrar la aplicación en Entra ID (una sola vez, lo hace un administrador)

1. [Portal de Azure](https://portal.azure.com) > **Microsoft Entra ID** > **Registros de aplicaciones** > **Nuevo registro**.
   - Nombre: `Covinoc Wolkvox Manager`.
   - Tipos de cuenta: **Solo cuentas de este directorio organizativo** (un solo inquilino).
   - URI de redirección: plataforma **Web**, `https://TU-DOMINIO/autenticacion`
     (para probar en local agrega también `http://localhost:8080/autenticacion`).
2. En **Información general** copia el **Id. de aplicación (cliente)** → `OIDC_CLIENT_ID`
   y el **Id. de directorio (inquilino)** → `OIDC_TENANT_ID`.
3. **Certificados y secretos** > **Nuevo secreto de cliente** → copia el **Valor** → `OIDC_CLIENT_SECRET`
   (guárdalo en el gestor de secretos de la nube; vence según la fecha que elijas).
4. **Permisos de API**: deja los delegados `openid`, `profile`, `email` y `offline_access` (Microsoft Graph).
5. Para que solo entren ciertas personas: **Aplicaciones empresariales** > `Covinoc Wolkvox Manager` >
   **Propiedades** > **¿Asignación requerida?** = **Sí**, y en **Usuarios y grupos** agrega a los
   coordinadores/supervisores (o un grupo).

### 2. Configurar la aplicación

| Variable | Valor |
|---|---|
| `OIDC_TENANT_ID` | Id. de directorio (inquilino) |
| `OIDC_CLIENT_ID` | Id. de aplicación (cliente) |
| `OIDC_CLIENT_SECRET` | Valor del secreto de cliente |
| `ALERTAS_SEGURIDAD_LOGIN` | Solo en local, para probarlo: `true` (en la nube ya está activo) |

Al abrir la página te lleva al inicio de sesión de Microsoft; después vuelves a la aplicación y
arriba a la derecha aparece tu nombre y **Cerrar sesión**. Si la sesión vence mientras usas la
página, avisa y te lleva a iniciar sesión otra vez.

## Despliegue en la nube

Se compila con PostgreSQL y se configura con variables de entorno:

```
mvn package -Dquarkus.profile=nube
```

| Variable | Para qué |
|---|---|
| `DB_URL`, `DB_USUARIO`, `DB_CLAVE` | Base de datos PostgreSQL (ej. `jdbc:postgresql://host:5432/alertas`) |
| `ALERTAS_CLAVE_MAESTRA` | Clave AES-256 en base64. Obligatoria en la nube. Debe ser la misma que la del `.env` local si se migran datos. |
| `OIDC_TENANT_ID`, `OIDC_CLIENT_ID`, `OIDC_CLIENT_SECRET` | Inicio de sesión con Entra ID (ver arriba). Obligatorias en la nube. |
| `HTTP_HOST=0.0.0.0` | Para aceptar conexiones del balanceador |
| `ALERTAS_ZONA_HORARIA` | Por defecto `America/Bogota` |

- Pon la aplicación detrás de **HTTPS** (lo da el servicio de la nube o un proxy). En el perfil
  `nube` ya se leen las cabeceras `X-Forwarded-*` del proxy y las redirecciones de inicio de sesión
  usan siempre `https`.
- Salud para el balanceador (no exige sesión): `/q/health`.

---

## Para desarrolladores

```
mvn quarkus:dev     modo desarrollo (recarga en caliente)
mvn test            pruebas (unitarias + flujo completo con Wolkvox y Teams simulados)
mvn package         genera target/covinoc-wolkvox-manager-3.0.0-runner.jar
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

Página web: `src/main/resources/META-INF/resources/` (HTML + JavaScript sin compilación;
cada pantalla es un módulo en `js/vistas/`).

**Para integrar con los sistemas de la empresa**: otro canal de alertas = implementar `Notificador`
y agregarlo en `FabricaNotificadores`; planta activa desde la base analítica = configurar `ALERTAS_PLANTA_BD_URL/_USUARIO/_CLAVE` en el
`.env` (solo lectura; se leen DOCUMENTO, NOMBRE ASESOR, COORDINADOR, VEHICULO, ESTADO y, en ASSET,
EXTENSIÓN WOLKVOX) y, para ACTIVITY y SEP, `ALERTAS_WOLKVOX_URL_INFO_AGENTES` (cruce por documento).
Solo se notifica en Teams a quien está en la planta activa; los demás conectados salen en las
advertencias del reporte.
