# Respuestas a las precisiones de observaciones RFID

**Fecha de observación:** 06/11/2026  
**Franja:** 15:40–18:00  
**Zona horaria:** `America/El_Salvador` (`-06:00`)  
**Entorno:** `PRUEBA`  
**Estado:** no se han generado ni enviado eventos definitivos.

> **Actualización:** para 53C, la versión vigente del contrato usa
> `INICIO_INTERCAMBIO_EXTERIOR` y `FIN_INTERCAMBIO_EXTERIOR`. Las secciones
> anteriores que describan 53C únicamente como `DETECCION` quedan sustituidas
> por esos tipos. EQ60 pertenece a 53G y no hay observaciones de 53K en esta
> jornada.

## 1. Catálogo de lectores y posiciones

El catálogo operativo contiene ocho puntos:

| `idLector` | Posición | Grupo o sentido | Ramales admitidos | Tipo |
|---:|---|---|---|---|
| 1 | `2A` | `TANDEM` | 53E, 53G | Posición interna |
| 2 | `2B` | `TANDEM` | 53E, 53G | Posición interna |
| 3 | `53A` | `A` | 53A | Posición interna |
| 4 | `53D-I` | `D` | 53D | Posición interna |
| 5 | `53D-D` | `D` | 53D | Posición interna |
| 6 | `53J` | `J` | 53J | Posición interna |
| 7 | `EXT-IDA` | `IDA` | 53C y 53K | Punto exterior |
| 8 | `EXT-REG` | `REGRESO` | 53C y 53K | Punto exterior |

No existe un lector independiente para la salida de terminal. La salida se
representa con `SALIDA_SISTEMA`, usando el mismo `uidTag` y `recorridoId` de
la visita.

Para 53C:

- `idLector=7` representa el punto exterior en sentido ida.
- `idLector=8` representa el punto exterior en sentido regreso.
- La selección depende del sentido registrado en la ficha.

La correspondencia de lectores y sentidos es parte del catálogo del sistema.
No se debe cambiar durante la preparación del archivo.

La misma correspondencia aplica a 53K. Si una visita observada contiene puntos
de 53C y 53K, ambos usan el mismo `uidTag` y `recorridoId`; solo cambia
`idLector` según el sentido (`7` para `EXT-IDA`, `8` para `EXT-REG`). No se
debe crear un segundo `LLEGADA_SISTEMA` al pasar de 53C a 53K dentro de la
misma visita.

## 2. Asociaciones de prueba y visitas de EQ60

Las asociaciones base disponibles son:

| Identificador de prueba | Ramal | `uidTag` |
|---|---|---|
| `TEST-C01` | `RUTA_53C` | `TAG-RFID-BUS-01` |
| `TEST-E01` | `RUTA_53E` | `TAG-TEST-E01` |
| `TEST-G01` | `RUTA_53G` | `TAG-TEST-G01` |
| `TEST-G02` | `RUTA_53G` | `TAG-TEST-G02` |
| `TEST-K01` | `RUTA_53K` | `TAG-TEST-K01` |

Para la máscara `EQ60`, se preparará una única identidad de autobús:

| Máscara | Identificador | `uidTag` | `recorridoId` |
|---|---|---|---|
| `EQ60` | `TEST-EQ60` | `TAG-TEST-EQ60` | `OBS-20261106-EQ60-001` |
| `EQ60` | `TEST-EQ60` | `TAG-TEST-EQ60` | `OBS-20261106-EQ60-002` |

Las dos visitas compartirán `TEST-EQ60` y `TAG-TEST-EQ60`, pero tendrán
`recorridoId` diferentes.

**Supuesto:** `TEST-EQ60` debe registrarse previamente en el catálogo del
backend con un único ramal. La preparación del CSV no modifica el catálogo.
Si las dos fichas asignan EQ60 a ramales diferentes, la asociación debe
revisarse antes de crear el archivo definitivo.

## 3. Representación de puntos exteriores de 53C y 53K

Las observaciones de 53C y 53K en `EXT-IDA` o `EXT-REG` se representarán
únicamente como:

```json
{
  "tipo": "DETECCION"
}
```

No se generarán para esos puntos:

- `ENTRADA_POSICION`
- `SALIDA_POSICION`
- `INICIO_SERVICIO`
- `FIN_SERVICIO`
- `SALIDA_SISTEMA`

Esto evita presentar una parada exterior como una transición de terminal. El
inicio y fin del intercambio de pasajeros se conservarán como detecciones
separadas, con sus tiempos originales, mientras no exista un tipo específico
de intercambio exterior en el contrato.

Con esta reproducción no se podrán obtener directamente los siguientes
indicadores para 53C ni 53K:

- llegada a terminal;
- ocupación de 2A o 2B;
- permanencia en posición interna;
- inicio o fin de servicio en terminal;
- salida de terminal;
- confirmación de liberación de una posición interna.

La detección física sí quedará conservada en el histórico de pruebas, siempre
que el `uidTag` y el lector estén registrados.

## 4. Zona compartida de 53E/53G

El sistema no tiene una posición denominada “zona compartida”. Solo existen
las posiciones `2A` y `2B`:

| Ramal observado | Posición disponible |
|---|---|
| 53E | `2A` o `2B` |
| 53G | `2A` o `2B` |

Cuando la ficha solo indique “zona habitual de detención” y no distinga una
posición individual, el escenario utilizará:

```text
zona compartida observada → 2A → idLector 1
```

Esta asignación es un **supuesto explícito del escenario**, no una medición
adicional. Si la ficha identifica 2B, se utilizará `idLector=2`.

## 5. Tiempo relativo, fecha original e instante ISO-8601

Cada bloque comenzará en `t=0`. Se conservarán tres datos separados:

| Dato | Ejemplo |
|---|---|
| `fechaOriginal` | `2026-11-06` |
| `bloque` | `EQ60-001` |
| `tiempoRelativo` | `00:00:00`, `00:03:00`, `00:15:00` |

Para producir `instante`, se elegirá una base del bloque:

```text
baseEscenario = 2026-11-06T15:40:00-06:00
instante = baseEscenario + tiempoRelativo
```

Ejemplo:

| Fecha original | Bloque | Tiempo relativo | Instante generado |
|---|---|---:|---|
| `2026-11-06` | `EQ60-001` | `00:00:00` | `2026-11-06T15:40:00-06:00` |
| `2026-11-06` | `EQ60-001` | `00:08:00` | `2026-11-06T15:48:00-06:00` |
| `2026-11-06` | `EQ60-001` | `00:15:00` | `2026-11-06T15:55:00-06:00` |

Así se conservan los intervalos observados sin confundir la fecha original
con la fecha de ejecución. `--rebase-now` se aplicará, si se autoriza, solo
durante el replay.

## 6. Eventos con el mismo instante

No se agregarán segundos ficticios cuando la ficha solo tenga precisión de
minutos.

Para eventos de la misma visita y con el mismo instante, el archivo mantendrá
un orden estable basado en la secuencia operativa:

1. `ENTRADA_POSICION`
2. `INICIO_SERVICIO`
3. `FIN_SERVICIO`
4. `SALIDA_POSICION`
5. `SALIDA_SISTEMA`

Este orden solo se aplicará si la ficha respalda la secuencia. Si no puede
determinarse el orden real, el evento se marcará para revisión en lugar de
inventar precisión temporal.

El backend procesa las solicitudes en el orden en que llegan. El campo
`instante` no reordena transacciones ya procesadas. Por eso el replay debe
enviar las filas secuencialmente y no en paralelo.

## 7. Inicio con `ENTRADA_POSICION` sin llegada observada

No está admitido como transición aplicada.

El backend requiere un estado activo previo para el mismo bus, canal y
`recorridoId`. Si se envía directamente `ENTRADA_POSICION` sin
`LLEGADA_SISTEMA`, el evento puede conservarse con la anomalía
`RECORRIDO_NO_ACTIVO`, pero la respuesta tendrá:

```json
{
  "aplicada": false,
  "conservada": true
}
```

No se debe inventar `LLEGADA_SISTEMA`.

Si no se observó ni se puede reconstruir la llegada a terminal, el bloque debe
comenzar con una `DETECCION` o quedar fuera de las transiciones operativas.
`INICIO_SERVICIO` tampoco sustituye la llegada ni la entrada: requiere que el
autobús ya esté en la posición.

## Condiciones pendientes antes del archivo definitivo

Antes de generar el archivo definitivo deben quedar confirmados:

1. el ramal único de `TEST-EQ60`;
2. la existencia previa de `TEST-EQ60` y `TAG-TEST-EQ60` en el catálogo;
3. si cada ficha 53E/53G distingue `2A`, `2B` o solo zona compartida;
4. el sentido (`IDA` o `REGRESO`) de cada observación exterior;
5. el orden de eventos que compartan únicamente precisión de minutos.

Hasta completar esas confirmaciones, no se debe ejecutar `rfid_replay.py`.
