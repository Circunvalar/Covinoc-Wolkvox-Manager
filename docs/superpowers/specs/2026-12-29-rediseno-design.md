# Rediseño de la interfaz (4.10.0)

## Intención
La app "se ve muy IA". Se busca un aspecto sobrio y empresarial, más cómodo de navegar:
encontrar una operación sin bajar la página, abrirla con un clic y tener menos entradas en el menú lateral.
Bocetos aprobados: `bocetos/boceto-division-*.png` y `bocetos/boceto-2.png` (repositorio de trabajo).

## Decidido con la persona
- Operaciones en **cuadros pequeños**, separados por división **Asset, Activity y SEP** (más "Sin división" si hay),
  cada grupo con su color. Clic en el cuadro abre la operación; **sin botones** en el cuadro.
- Cada cuadro: nombre, servidor, estado de alertas (verde encendidas, rojo error, ámbar falta algo, gris apagadas),
  exportes de hoy x/y con barrita, cargues de hoy.
- Arriba: buscador, filtro Todas/Asset/Activity/SEP, botón "Nueva operación" y resumen del día.
- Dentro de una operación, menú lateral de 5 entradas: Campañas y exportes, Cargue de listas, Avance preview,
  Alertas, Datos de la operación. Las subpáginas pasan a pestañas.
- Alertas con 4 pestañas: Envío y tarjeta, Planta y skills, Reglas y perfiles, Seguimiento del día
  (desconexiones, excepciones, reportes). El reporte manual vive en Seguimiento del día.
- Día: azules claros (fondo #EEF3F8, superficies blancas, azul acero #2563A6). Noche: azul marino profundo (#08121F).
- Barra superior azul oscuro, letra Public Sans (incluida en la app, funciona sin internet), esquinas poco redondeadas,
  menos tarjetas: secciones separadas por líneas finas.

## Enfoques considerados
1. Solo cambiar tema y colores: rápido, pero no arregla la navegación (rechazado: la persona pidió reordenar).
2. Reescribir todas las páginas: demasiado riesgo para la lógica ya probada.
3. **Elegido:** nuevo tema + nuevo panel + nuevo marco de operación con pestañas por ruta que reúnen las páginas
   existentes sin tocar su lógica.

## Restricciones
- CSP `style-src 'self'`: nada de estilos en línea; clases en `app.css`.
- Las direcciones viejas (`/alertas/skills`, `/exportes`, etc.) siguen funcionando (redirigen o son la pestaña).
- Pruebas y compilación deben pasar. Versión 4.10.0 en pom.xml, ejecutar.bat, README.md y package.json.

## Lo que decide quien construye
Textos de ayuda, tamaños exactos, orden de secciones dentro de cada pestaña.
