# Resumen del cambio: intercambio exterior 53C

## Objetivo

Adaptar la preparación de observaciones manuales de 53C sin modificar sus
tiempos originales ni enviar eventos al backend. EQ60 pertenece a 53G y tiene
dos visitas distintas; no forma parte de ejemplos de 53C/53K. No hay
observaciones de 53K en esta jornada.

## Cambios realizados

- Se añadieron `INICIO_INTERCAMBIO_EXTERIOR` y
  `FIN_INTERCAMBIO_EXTERIOR` al contrato RFID.
- El primer evento representa llegada al punto e inicio del intercambio.
- El segundo representa fin del intercambio y salida del punto.
- El backend valida que ambos eventos usen el mismo bus, recorrido y lector.
- La preparación rechaza `DETECCION` para 53C y los tipos exteriores para 53K
  en esta jornada.
- Se mantuvo la correspondencia de lectores:
  - `idLector=7`: `EXT-IDA`.
  - `idLector=8`: `EXT-REG`.
- Las métricas exteriores se guardan bajo `intercambioExterior`, separadas de
  `servicioEnPosicion` y `permanenciaSistema`.
- La media exterior incluye `mediaMinutos` y `mediaSegundos`.

## Documento generado

Se añadió:

```text
docs/tabla-previa-envio-observaciones-20261106.md
```

El documento contiene:

- tabla previa al envío;
- ramal y máscara;
- `recorridoId`;
- acción observada;
- tiempo relativo;
- mensajes correspondientes;
- lector;
- supuestos técnicos;
- ejemplos JSON;
- reglas de identidad de 53C;
- limitaciones analíticas del intercambio exterior.

## Representación actual

Cada observación exterior se prepara con una estructura similar a:

```json
{
  "mensajeId": "OBS-20261106-53C-001-E001",
  "dispositivoId": "observacion-manual-20261106",
  "canal": "observacion-20261106",
  "uidTag": "TAG-TEST-C01",
  "idLector": 7,
  "instante": "2026-11-06T15:40:00-06:00",
  "tipo": "INICIO_INTERCAMBIO_EXTERIOR",
  "recorridoId": "OBS-20261106-53C-001"
}
```

Para el sentido de regreso se utiliza `idLector=8`. El primer registro
solicitado conserva `00:00:00.000`; el segundo conserva `00:00:53.090`, por lo
que la duración esperada es `53.090` segundos. La hora base se asignará al
momento de preparar la reproducción.

## Limitaciones conocidas

Con los tipos exteriores, el backend calcula la diferencia entre inicio y fin,
pero no mezcla esa duración con las métricas internas. No calcula
automáticamente:

- permanencia en posición;
- llegada o salida de terminal;
- tasa de servicio;
- ocupación de 2A o 2B.

## Validación y estado

- Se verificó la sintaxis de la herramienta Python.
- Se verificó el formato de los cambios con `git diff --check`.
- Se añadieron tipos y validación de secuencia exterior en el backend.
- Se mantuvo el canal de pruebas.
- Se eliminó el artefacto temporal `tools/__pycache__`.
- Los cambios se publicaron en la rama:

```text
feat/preparar-observaciones-rfid
```

- No se ejecutó `rfid_replay.py`.
- No se realizaron solicitudes HTTP.
- No se enviaron eventos.
- No se modificó la aplicación en ejecución ni la base de datos.
