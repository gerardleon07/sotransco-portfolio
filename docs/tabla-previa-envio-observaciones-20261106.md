# Tabla previa al envío: observaciones exteriores 53C

**Estado:** preparación documental; no se han enviado eventos.  
**Fecha original:** `2026-11-06`  
**Zona horaria:** `America/El_Salvador` (`-06:00`)  
**Regla temporal:** se conservan los tiempos relativos e intervalos originales.

## Regla de identidad

Cada visita de 53C usa un único `uidTag` y un único `recorridoId`. Las dos
visitas de `EQ60` pertenecen a 53G, no a 53C ni a 53K, y deben prepararse en
recorridos distintos. No hay observaciones de 53K en esta jornada.

El lector sí cambia según el sentido:

| Sentido observado | Posición | `idLector` |
|---|---|---:|
| Ida | `EXT-IDA` | 7 |
| Regreso | `EXT-REG` | 8 |

El ramal del autobús sigue siendo el registrado previamente para su `uidTag`.

## Tabla previa

| Ramal | Máscara | `recorridoId` | Acción observada | Tiempo relativo | Mensajes correspondientes | Lector | Supuesto técnico |
|---|---|---|---|---:|---|---:|---|
| 53C | `53C-1` | `OBS-20261106-53C-001` | Llegada al punto e inicio del intercambio | `00:00:00.000` | 1 × `INICIO_INTERCAMBIO_EXTERIOR` | 7 u 8 | No se crea `LLEGADA_SISTEMA`; el punto es exterior. |
| 53C | `53C-1` | `OBS-20261106-53C-001` | Salida del punto y fin del intercambio | `00:00:53.090` | 1 × `FIN_INTERCAMBIO_EXTERIOR` | Igual al sentido | Debe seguir al inicio con el mismo lector y recorrido. |

Las filas son una **plantilla de correspondencia**, no datos definitivos. Los
tiempos y máscaras deben sustituirse por los valores de las fichas manuales.
No se deben agregar segundos para ordenar observaciones con precisión de
minutos.

## Estructura de mensajes

La llegada con inicio del intercambio se convierte en:

```json
{
  "mensajeId": "OBS-20261106-53C-001-E001",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-TEST-C01",
  "idLector": 7,
  "instante": "BASE_ASIGNADA-06:00",
  "tipo": "INICIO_INTERCAMBIO_EXTERIOR",
  "recorridoId": "OBS-20261106-53C-001"
}
```

La salida con fin del intercambio se convierte en:

```json
{
  "mensajeId": "OBS-20261106-53C-001-E002",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-TEST-C01",
  "idLector": 8,
  "instante": "BASE_ASIGNADA+00:00:53.090-06:00",
  "tipo": "FIN_INTERCAMBIO_EXTERIOR",
  "recorridoId": "OBS-20261106-53C-001"
}
```

## Qué no debe hacerse

- No enviar `LLEGADA_SISTEMA` para iniciar la visita exterior.
- No convertir el punto exterior en `ENTRADA_POSICION`.
- No usar `INICIO_SERVICIO`/`FIN_SERVICIO` para el intercambio exterior.
- No cambiar `uidTag` ni `recorridoId` entre el inicio y el fin de una visita.

## Resultado analítico

Con los tipos exteriores, el histórico conservará y medirá:

- duración del intercambio exterior;
- cantidad de intercambios completados.

No calculará como métricas de terminal:

- permanencia en posición;
- llegada o salida de terminal;
- tasa de servicio de terminal;
- ocupación de 2A/2B.

Los tipos `INICIO_INTERCAMBIO_EXTERIOR` y `FIN_INTERCAMBIO_EXTERIOR` son la
adaptación mínima implementada para separar el intercambio exterior de las
métricas internas.

## Ejemplo solicitado

Para el primer registro de 53C:

```text
inicio relativo: 00:00:00.000
fin relativo:    00:00:53.090
duración:        53.090 segundos
```

La hora base ISO-8601 se asignará posteriormente para la reproducción. No se
modifica esta duración ni se inventa una fecha de ejecución en este documento.
