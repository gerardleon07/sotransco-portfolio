# Ingestión RFID y calidad del panel

La escritura RFID usa `BEGIN IMMEDIATE`: reserva el escritor SQLite antes de leer deduplicación y estado. El acuse se devuelve después de COMMIT. `busy_timeout=5000` limita la espera; si se agota, la API devuelve 503. Un dispositivo debe conservar el mensaje pendiente y reenviarlo con el mismo `mensajeId`, `dispositivoId` y contenido ante 503, timeout o pérdida del acuse, usando espera creciente y dispersión entre reintentos. Un contenido distinto bajo la misma identidad devuelve conflicto. No generar un nuevo mensajeId al reintentar.

El panel incluye por posición `idLector`, `grupo`, `capacidad`, `ultimaLectura` (milisegundos Unix) y `vigenciaMs`. Los grupos IDA/REGRESO identifican posiciones exteriores, independientemente de su código visible. La hora corresponde a la última observación aplicada; la consulta del panel no la renueva.

La vigencia inicial conservadora es 90000 ms. Puede ajustarse al despliegue con `-Dtelemetria.rfid.vigenciaMs=...` (valor positivo). Debe calibrarse según frecuencia de lectura/heartbeat del hardware: una instalación que emite solo transiciones puede permanecer ocupada correctamente sin eventos nuevos. La UI conserva esa ocupación histórica, pero indica que no tiene confirmación reciente. Este umbral no certifica cumplimiento GTFS.

Sin lecturas, el estado es Sin información. Una lectura reciente permite mostrar Ocupado o Libre confirmado. Al superar la vigencia, o fallar la conexión, se muestra Desactualizado. Los agregados exteriores permanecen Sin confirmar si alguna posición carece de confirmación reciente.

Validación: prueba HTTP de 32 mensajes concurrentes, comprobación de persistencia y reenvío idempotente en TelemetriaStressTest, usando base temporal. No representa una certificación de capacidad de flota.

## Reproducción desde otro equipo

El backend no necesita leer archivos ni escribir SQLite para simular sensores. Un
proceso externo puede leer un CSV/JSON y enviar cada evento por HTTP al mismo
receptor de pruebas:

```bash
python3 tools/rfid_replay.py tools/escenario_tesis.csv \
  --url http://HOST_DEL_BACKEND:8080/api/rfid/pruebas \
  --key "$SOTRANSCO_RFID_CLAVE_PRUEBAS" \
  --speed 60
```

`--speed 60` reproduce un minuto del archivo en un segundo real; `--speed 0`
envía la secuencia sin esperar. `--rebase-now` desplaza la última lectura al
momento actual, para que aparezca en el Dashboard y en la jornada actual.
`--run-id prueba-001` crea identificadores nuevos y permite repetir el mismo
CSV sin colisiones. `--dry-run` valida el archivo y muestra el JSON
sin contactar al servidor. Ante timeout o respuestas 408/429/5xx el script
reintenta el mismo `mensajeId`, porque el backend garantiza deduplicación
idempotente. Nunca se debe generar otro `mensajeId` para reintentar un evento.

## Preparación desde fichas manuales

Para observaciones de una fecha histórica, primero se debe preparar un archivo
sin contactar al backend. Usa `tools/observaciones_20261106.template.csv` como
plantilla y completa únicamente los eventos respaldados por la ficha. La
herramienta no infiere entradas, salidas ni servicios desde una detección:

```bash
python3 tools/preparar_observaciones.py \
  observaciones-20261106.csv eventos-20261106.csv
```

La entrada requiere `fecha`, `hora`, `mascara`, `ramal`, `idLector`, `tipo` y
`recorridoId`; `fase` es obligatoria solo para `INICIO_SERVICIO` y
`FIN_SERVICIO`. Para 53C se admiten
`INICIO_INTERCAMBIO_EXTERIOR` y `FIN_INTERCAMBIO_EXTERIOR`; representan,
respectivamente, llegada con inicio del intercambio y salida con fin del
intercambio. La hora se interpreta como America/El_Salvador (`-06:00`).
La plantilla de la primera visita está en
`tools/observaciones_53c_20261106.template.csv`.
Las máscaras se asignan a tags de prueba por ramal (`53G-1` puede mapearse a
`TAG-TEST-G01`). Para una asociación estable y explícita se puede proporcionar
un archivo `mascara,uidTag,ramal` con `--uid-map`. El resultado queda ordenado
por instante y es el único archivo que posteriormente debe pasar a
`rfid_replay.py`.

El CSV de ejemplo es una demostración controlada: contiene una llegada, dos
minutos de espera, una fase de abordaje de cinco minutos y una salida. Usa
`TAG-RFID-BUS-01`, que crea `SOTRANSCO_DATOS_PRUEBA=true`. Para otra instalación
debe sustituirse el `uidTag` y el lector por valores del catálogo. Este flujo
representa la entrada de un gateway RFID externo sin afirmar que el archivo sea
un sensor físico.

## Configuración mínima en Render

SQLite conserva los experimentos, el histórico y las lecturas en el archivo configurado
por `SOTRANSCO_SQLITE_URL`. En Render, el servicio debe usar un Persistent Disk
montado en la ruta que contiene ese archivo; sin disco persistente, un reinicio o
redeploy puede crear una base vacía y hacer que los análisis guardados dejen de estar
disponibles. La persistencia del proceso no sustituye las copias de seguridad del disco.

En **Environment** configura estas variables y vuelve a desplegar:

```text
SOTRANSCO_ADMIN_INICIAL_USUARIO=admin
SOTRANSCO_ADMIN_INICIAL_PASSWORD=una-clave-de-12-o-mas-caracteres
SOTRANSCO_DATOS_PRUEBA=true
TELEMETRIA_RFID_REAL_HABILITADO=true
TELEMETRIA_RFID_CLAVE_REAL=una-clave-distinta-de-32-o-mas-caracteres
```

Spring convierte automáticamente los nombres en mayúsculas a las propiedades
`telemetria.rfid.*`. Para ejecutar la prueba contra las pantallas, usa el
endpoint real:

```bash
python3 tools/rfid_replay.py tools/escenario_tesis.csv \
  --url https://TU-BACKEND.onrender.com/api/rfid/lecturas \
  --key "$TELEMETRIA_RFID_CLAVE_REAL" \
  --rebase-now --run-id prueba-001 --speed 0
```

Después actualiza Dashboard e Histórico. El mismo archivo no debe enviarse dos
veces con los mismos `mensajeId`: el segundo envío será reconocido como
duplicado. Para una nueva jornada cambia la fecha y los `mensajeId`.

## Fuente global de datos

El selector superior permite activar **Modo de pruebas** con un canal exacto
(por defecto `observacion-20261106`, usado por el CSV preparado del 6 de noviembre).
La selección se conserva en este navegador y se aplica al Dashboard, RFID,
estadísticas e histórico; los bloques enviados desde histórico al simulador
conservan la fuente elegida. Cambiar de fuente reinicia las vistas y descarta el
bloque del simulador de la fuente anterior. **Volver a real** restaura `REAL/REAL`.

Este modo selecciona datos; no crea otra base de datos. Los catálogos y la
configuración son compartidos. Las órdenes de despacho real se ocultan en pruebas.
En histórico de observaciones exteriores, el contador representa pares completos
de inicio/fin de intercambio, igual que el detalle, y no despachos de terminal.
Las jornadas se agrupan por fecha de El Salvador (UTC−6).
