# Sistema visual SOTRANSCO

`src/main.jsx` carga `src/index.css`, que centraliza las importaciones.

La estructura visual sigue `DESIGN.md`: superficies discretas, tipografía sin pesos
superiores a 590, bordes finos y radios de 12px para paneles y 6px para controles.
La paleta se adapta a la marca roja y blanca por indicación del usuario: sustituye
el acento lima de la referencia. El rojo se reserva principalmente para la acción
principal, la identificación de marca y los indicadores de selección. Los estados
operativos conservan textos explícitos y colores secundarios de baja saturación.

- `theme.css`: tokens de marca, tipografía, radios y colores semánticos de ambos temas.
- `base.css`: documento, foco de teclado y reducción de movimiento.
- `components/`: login, reloj y controles compartidos de telemetría.
- `features/`: métricas, laboratorio, operación y configuración; selectores por pantalla.

El tema oscuro usa fondos `#08090a`, `#0f1011` y `#161718`, texto blanco suave y
acento `#b94350`. El tema claro usa superficies blancas, canvas gris tenue y rojo
profundo `#a12632`. Las acciones principales tienen texto blanco en ambos modos.
El foco usa un rojo más claro en oscuro para distinguirse sobre el fondo carbón.
Los colores se definen una sola vez, mediante variables semánticas; las utilidades
de Tailwind consultan esas mismas variables con `@theme inline`.

`useTheme` conserva la elección en `localStorage.theme`; sin preferencia guardada,
se inicia en oscuro. El selector funciona en el login y en todas las vistas.
La familia principal busca Inter Variable o Inter instalada y usa `system-ui` como
alternativa, según la referencia, sin depender de fuentes externas. Los identificadores
y metadatos técnicos usan la familia monoespaciada del sistema.

El contenido operativo mantiene sus distribuciones responsivas y sus tablas.
El contenedor principal tiene un ancho máximo de 1200px. Las tarjetas de rutas usan
hasta dos columnas; los resúmenes numéricos compactos mantienen su distribución.
La separación entre controles se basa en 8/12/24px, con objetivos táctiles de al menos
44px. La densidad de las vistas operativas adapta el ritmo de la referencia de marketing.

## Mantenimiento

1. Importar cada CSS una sola vez desde `src/index.css`.
2. Mantener los tokens compartidos en `theme.css` y los prefijos de cada pantalla.
3. Conservar la capa `components` del login y el orden de las hojas de las vistas.
4. Usar `--action-bg`/`--action-text` para acciones principales y superficies neutras
   para acciones secundarias. Evitar varios botones de marca en una misma vista.
5. Verificar ambos temas, navegación por teclado, móvil y movimiento reducido.
