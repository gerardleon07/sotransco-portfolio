# Evidencia sintética reproducible

Este paquete documenta una ejecución sintética del laboratorio SOTRANSCO. No contiene credenciales, tokens ni datos personales.

## Importante sobre la correspondencia

El replay RFID y el experimento de laboratorio son dos demostraciones relacionadas, pero no son el mismo caso:

- `eventos.jsonl` contiene ocho eventos relativos a un recorrido RFID y produce una permanencia esperada de 10 minutos.
- `resultado-experimento.json` contiene un caso de laboratorio independiente con minutos relativos, salida programada en el minuto 15 y permanencia obtenida de 15 minutos.

Por ello, el paquete demuestra recepción HTTP, cálculo independiente y ejecución reproducible del laboratorio, pero **no demuestra todavía un flujo end-to-end RFID → Histórico → Simulador**. La correspondencia exacta y los criterios están en `correspondencia-verificacion.json`.

## Resultado principal

- 1 llegada
- 1 despacho
- 0 recorridos abiertos
- 15 minutos de permanencia
- 0 minutos de retraso
- 6 minutos de visita a posición en el replay RFID
- 11.67% de utilización temporal de la posición en el caso de laboratorio

## Archivos

- `eventos.jsonl`: eventos generados por el replay RFID.
- `calculo-independiente.json`: cálculo manual de tiempos del escenario.
- `recepcion.txt`: respuestas de recepción HTTP.
- `resultado-experimento.json`: caso y resultado completo del laboratorio.
- `indice-evidencia.json`: verificaciones, resultado y limitaciones.
- `correspondencia-verificacion.json`: versión, condiciones, transformación y resultados esperados/obtenidos.

Los datos son sintéticos. La recepción HTTP fue comprobada, pero no constituye validación con lectores físicos ni con la operación real.
