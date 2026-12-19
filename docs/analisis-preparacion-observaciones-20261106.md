# Análisis y preparación de observaciones RFID

## Alcance

Este documento define cómo transformar fichas de observación manual del
06/11/2026, entre las 15:40 y las 18:00 en la zona horaria
`America/El_Salvador` (`-06:00`), en eventos compatibles con SOTRANSCO.

Los datos se reproducirán por un canal de pruebas separado de la operación
real. No se deben ejecutar envíos hasta revisar y aprobar el archivo generado.
La fecha original de observación debe conservarse; opcionalmente, durante la
reproducción se puede desplazar el escenario al momento actual.

> **Contrato vigente:** las observaciones 53C de esta jornada usan
> `INICIO_INTERCAMBIO_EXTERIOR` y `FIN_INTERCAMBIO_EXTERIOR` para medir por
> separado el intercambio exterior. EQ60 pertenece a 53G y no hay observaciones
> de 53K en esta jornada.

## Endpoint de pruebas

```http
POST {BACKEND_URL}/api/rfid/pruebas
Content-Type: application/json
X-RFID-Key: ${TELEMETRIA_RFID_CLAVE_PRUEBAS}
```

La clave debe tener al menos 32 caracteres y no debe compartirse en archivos,
documentación ni comandos registrados. El backend usa la variable
`TELEMETRIA_RFID_CLAVE_PRUEBAS`; el replay local puede leerla desde
`SOTRANSCO_RFID_CLAVE_PRUEBAS`.

El endpoint `/api/rfid/lecturas` corresponde a operación real y no se utilizará
para este experimento.

## Modelo de eventos

El lector físico puede transmitir únicamente una identificación y ubicación:

```text
<uidTag>;<idLector>
```

Esa trama no determina por sí sola si ocurrió una llegada, entrada, salida o
servicio. Para reconstruir eventos operativos, el archivo debe declarar
explícitamente `tipo`, `recorridoId` y, cuando corresponda, `fase`.

### Detección física

```json
{
  "mensajeId": "OBS-20261106-53C-001-E001",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-RFID-BUS-01",
  "idLector": 7,
  "instante": "2026-11-06T15:40:00-06:00",
  "tipo": "DETECCION",
  "recorridoId": "OBS-20261106-53C-001"
}
```

`DETECCION` se conserva, pero no cambia la ocupación ni confirma una
transición operativa.

### Eventos operativos

Los tipos admitidos para este escenario son:

- `LLEGADA_SISTEMA`
- `ENTRADA_POSICION`
- `SALIDA_POSICION`
- `INICIO_SERVICIO`
- `FIN_SERVICIO`
- `SALIDA_SISTEMA`

Ejemplo de entrada:

```json
{
  "mensajeId": "OBS-20261106-53G-001-E002",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-TEST-G01",
  "idLector": 1,
  "instante": "2026-11-06T15:44:00-06:00",
  "tipo": "ENTRADA_POSICION",
  "recorridoId": "OBS-20261106-53G-001"
}
```

Ejemplo de inicio y fin de servicio:

```json
{
  "mensajeId": "OBS-20261106-53G-001-E003",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-TEST-G01",
  "idLector": 1,
  "instante": "2026-11-06T15:48:00-06:00",
  "tipo": "INICIO_SERVICIO",
  "recorridoId": "OBS-20261106-53G-001",
  "fase": "ABORDAJE"
}
```

```json
{
  "mensajeId": "OBS-20261106-53G-001-E004",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-TEST-G01",
  "idLector": 1,
  "instante": "2026-11-06T15:55:00-06:00",
  "tipo": "FIN_SERVICIO",
  "recorridoId": "OBS-20261106-53G-001",
  "fase": "ABORDAJE"
}
```

## Catálogo completo de lectores y posiciones

El catálogo lógico actual contiene ocho puntos. La salida de terminal no es un
lector adicional: se representa operativamente mediante `SALIDA_SISTEMA` y,
cuando corresponde, se registra en la última posición observada antes de salir.

| `idLector` | Posición lógica | Grupo/sentido | Ramales admitidos | Naturaleza |
|---:|---|---|---|---|
| 1 | `2A` | `TANDEM` | 53E, 53G | Posición interna |
| 2 | `2B` | `TANDEM` | 53E, 53G | Posición interna |
| 3 | `53A` | `A` | 53A | Posición interna |
| 4 | `53D-I` | `D` | 53D | Posición interna |
| 5 | `53D-D` | `D` | 53D | Posición interna |
| 6 | `53J` | `J` | 53J | Posición interna |
| 7 | `EXT-IDA` | `IDA` | 53C, 53K | Punto exterior, sentido ida |
| 8 | `EXT-REG` | `REGRESO` | 53C, 53K | Punto exterior, sentido regreso |

Para 53C se usarán los lectores 7 u 8 según el sentido registrado en la ficha.
Para 53K se aplica la misma correspondencia. La asignación de 53C/53K a
sentido es una regla del catálogo, no una inferencia adicional del archivo.

Para 53E/53G no existe una posición llamada “zona compartida”. El escenario
adoptará `2A` como representación de la zona compartida cuando la ficha no
distinga 2A de 2B. Esta es una **suposición explícita del escenario**. Si la
ficha sí distingue la posición, se usará 2A o 2B según corresponda.

## Catálogo de autobuses de prueba

Con `SOTRANSCO_DATOS_PRUEBA=true`, el backend dispone de identificadores como:

| Identificador | Ramal | `uidTag` |
|---|---|---|
| `TEST-C01` | `RUTA_53C` | `TAG-RFID-BUS-01` |
| `TEST-E01` | `RUTA_53E` | `TAG-TEST-E01` |
| `TEST-G01` | `RUTA_53G` | `TAG-TEST-G01` |
| `TEST-G02` | `RUTA_53G` | `TAG-TEST-G02` |
| `TEST-K01` | `RUTA_53K` | `TAG-TEST-K01` |

Una máscara observada como `53C-1` debe conservar una asociación estable, por
ejemplo:

```text
máscara:       53C-1
identificador: TEST-C01
uidTag:        TAG-RFID-BUS-01
ramal:         RUTA_53C
```

Si una unidad aparece en dos visitas, debe conservar el mismo `uidTag`.

Para las dos visitas de `EQ60`, la asociación de escenario será:

| Máscara | Identificador de prueba | `uidTag` | `recorridoId` |
|---|---|---|---|
| `EQ60` | `TEST-EQ60` | `TAG-TEST-EQ60` | `OBS-20261106-EQ60-001` |
| `EQ60` | `TEST-EQ60` | `TAG-TEST-EQ60` | `OBS-20261106-EQ60-002` |

Esto conserva la identidad del autobús y separa sus dos visitas. El ramal
registrado en el catálogo de `TEST-EQ60` debe ser el mismo en ambas visitas;
esa es una **suposición necesaria** porque el backend asocia un único ramal a
cada `uidTag`. Si las fichas muestran dos ramales diferentes, no se debe
silenciar el conflicto: habrá que revisar la identificación antes de generar
el archivo definitivo.

La asociación `TEST-EQ60`/`TAG-TEST-EQ60` debe existir en el catálogo de
pruebas antes de enviar. Preparar el CSV no modifica ese catálogo.

## Puntos exteriores de 53C

Para este escenario, una observación en `EXT-IDA` o `EXT-REG` se representará
únicamente como `DETECCION`. No se generarán `ENTRADA_POSICION`,
`SALIDA_POSICION`, `INICIO_SERVICIO`, `FIN_SERVICIO` ni
`SALIDA_SISTEMA` para convertir una parada exterior en una entrada o salida de
terminal.

La reproducción exterior no podrá producir directamente indicadores de:

- llegada a terminal;
- ocupación de 2A/2B;
- permanencia en posición interna;
- inicio o fin de servicio en terminal;
- salida de terminal;
- confirmación de órdenes de liberación de una posición interna.

El backend admite tipos operativos para puntos configurados, pero esa capacidad
técnica no se usará aquí porque las fichas de 53C describen una parada exterior,
no una transición de terminal.

## Reglas de campos

| Campo | Regla |
|---|---|
| `mensajeId` | Obligatorio, máximo 100 caracteres y único por dispositivo. |
| `dispositivoId` | Obligatorio, máximo 100 caracteres. |
| `canal` | Obligatorio en pruebas, máximo 100 caracteres. |
| `uidTag` | Obligatorio, máximo 128 caracteres y previamente registrado. |
| `idLector` | Entero entre 1 y 65535; debe existir y estar activo. |
| `instante` | ISO-8601 con zona horaria; usar `-06:00` para El Salvador. |
| `tipo` | Debe pertenecer al conjunto admitido. |
| `recorridoId` | Obligatorio para eventos operativos; se comparte por visita. |
| `fase` | Obligatoria en inicio/fin de servicio y prohibida en otros tipos. |

Las fases válidas son `DESEMBARQUE`, `ABORDAJE` e `INTERCAMBIO`.

## Secuencias y datos incompletos

- No se inventa una llegada si la ficha no la respalda.
- No se inventa una salida si no fue observada o reconstruible.
- Un recorrido incompleto conserva solo los eventos respaldados.
- Una detección exterior no cambia la ocupación de terminal.
- Servicio sin entrada válida puede rechazarse como
  `SERVICIO_SIN_ENTRADA_EN_POSICION`.
- Una entrada o salida incompatible puede conservarse con anomalía sin
  modificar el estado operativo.
- Reenviar el mismo evento con la misma identidad y contenido es idempotente.

## Preparación local

La herramienta `tools/preparar_observaciones.py` no contacta al backend. Recibe
una ficha CSV y produce un CSV compatible con `tools/rfid_replay.py`.

La ficha de entrada requiere:

```text
fecha,hora,mascara,ramal,idLector,tipo,recorridoId,fase
```

La plantilla está en:

```text
tools/observaciones_20261106.template.csv
```

Preparación:

```bash
python3 tools/preparar_observaciones.py \
  observaciones-20261106.csv \
  eventos-20261106.csv
```

Para asociaciones explícitas de máscaras:

```text
mascara,uidTag,ramal
53C-1,TAG-RFID-BUS-01,RUTA_53C
53G-1,TAG-TEST-G01,RUTA_53G
```

```bash
python3 tools/preparar_observaciones.py \
  observaciones-20261106.csv \
  eventos-20261106.csv \
  --uid-map mapa-mascaras.csv
```

La herramienta ordena por instante y valida tipos, fases, lectores, ramales,
recorridos y asociaciones. No crea horarios programados ni transiciones
inferidas.

## Tiempo relativo y fecha original

Cada bloque se modelará con un tiempo relativo común `t=0`. El archivo de
trabajo conservará separadamente:

```text
fechaOriginal   = 2026-11-06
bloque          = EQ60-001
tiempoRelativo  = 00:00:00, 00:03:00, ...
```

Al producir el CSV de replay se elegirá una base ISO-8601, por ejemplo:

```text
baseEscenario = 2026-11-06T15:40:00-06:00
instante = baseEscenario + tiempoRelativo
```

Así se mantienen la fecha observada, la identidad del bloque y las
duraciones/intervalos internos. `--rebase-now` solo se aplicará posteriormente
al replay aprobado; no cambia la ficha original.

## Orden con el mismo instante

No se agregarán segundos ficticios cuando la ficha solo tenga precisión de
minutos. El orden se conservará mediante el orden de filas del archivo y el
orden de envío:

1. `ENTRADA_POSICION`
2. `INICIO_SERVICIO`
3. `FIN_SERVICIO`
4. `SALIDA_POSICION`
5. `SALIDA_SISTEMA`

Esta secuencia solo se aplicará cuando los eventos pertenezcan a la misma
visita y la ficha respalde ese orden. El backend procesa en el orden de llegada
de las solicitudes; el campo `instante` no reordena transacciones ya recibidas.
Por ello, el archivo definitivo debe mantener una secuencia estable para
empates y no debe enviarse en paralelo.

## Inicio sin llegada a terminal

El backend no admite comenzar una visita con `ENTRADA_POSICION` cuando no
existe un estado activo previo para el mismo bus, canal y `recorridoId`. La
respuesta conserva el evento con la anomalía `RECORRIDO_NO_ACTIVO`, pero
`aplicada` será falso. No se debe inventar `LLEGADA_SISTEMA`.

Por tanto, si no se observó ni se puede reconstruir la llegada a terminal,
el bloque debe comenzar con una `DETECCION` o quedar fuera del conjunto de
transiciones operativas. Un `INICIO_SERVICIO` tampoco puede sustituir la
entrada: requiere que el autobús ya esté en la posición.

## Reproducción posterior

La reproducción todavía no forma parte de la preparación. Cuando el archivo
sea aprobado, se podrá validar sin enviar:

```bash
python3 tools/rfid_replay.py eventos-20261106.csv \
  --url http://localhost:8080/api/rfid/pruebas \
  --key "$SOTRANSCO_RFID_CLAVE_PRUEBAS" \
  --dry-run
```

Opciones disponibles:

- `--speed 1`: conserva los intervalos observados.
- `--speed 60`: reproduce un minuto observado en un segundo real.
- `--speed 0`: envía la secuencia sin esperar.
- `--rebase-now`: desplaza el último evento al momento actual.
- `--run-id`: crea identificadores nuevos para repetir el archivo.
- `--dry-run`: valida y muestra sin realizar solicitudes HTTP.

El replay envía las filas en orden y conserva el mismo `mensajeId` al reintentar.

## Comprobación de recepción

Una recepción aplicada responde con una estructura similar a:

```json
{
  "mensajeId": "OBS-20261106-53G-001-E002",
  "orden": 42,
  "entorno": "PRUEBA",
  "canal": "observacion-20261106",
  "duplicado": false,
  "aplicada": true,
  "anomalia": null,
  "conservada": true
}
```

Consulta del canal:

```http
GET {BACKEND_URL}/api/observaciones/pruebas?canal=observacion-20261106
```

Consulta del panel:

```http
GET {BACKEND_URL}/api/observaciones/pruebas/panel?canal=observacion-20261106
```

`conservada: true` confirma persistencia. `aplicada: true` confirma que el
evento modificó el estado operativo. `aplicada: false` significa que fue
conservado sin modificarlo, por ejemplo una detección o un evento con anomalía.
