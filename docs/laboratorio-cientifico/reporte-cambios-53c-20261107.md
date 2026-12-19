# Reporte para revisión de tesis: laboratorio y seguimiento RFID 53C

Fecha: 7 de noviembre de 2026 (El Salvador).

## Conclusión sobre el simulador anterior

El nuevo laboratorio tiene un flujo independiente. El menú Simulador abre ahora
el laboratorio de jornadas; la herramienta anterior sigue disponible mediante
«Simulador anterior» → «Abrir simulador anterior». Cambió el acceso predeterminado.

La revisión de diferencias desde antes de incorporar el laboratorio
(`4bb64cb^`) hasta el perfil experimental (`033038f`) no muestra cambios en:

- `sotransco-frontend/src/features/simulacion/VistaSimulador.jsx`.
- `sotransco-backend/src/main/java/com/sotransco/telemetria/simulacion/`.
- `sotransco-backend/src/main/java/com/sotransco/telemetria/simulacion/web/SimulacionController.java`.

La corrección visual que acompaña este reporte tampoco modifica esos archivos.
Esta evidencia acredita conservación del código de esos componentes; no sustituye
una comprobación funcional de regresión del sistema integrado. Se comparte la
aplicación, infraestructura y navegación, por lo que no se afirma independencia
absoluta de todos los efectos indirectos.

## Cambios realizados y efecto esperado

| Cambio | Efecto |
| --- | --- |
| Modo REAL/PRUEBA y canal global (`770e4c0`) | Permite seleccionar la fuente que consultan las pantallas integradas. |
| Laboratorio auditable (`4bb64cb`) | Histórico → captura inmutable → rutas → criterios → ejecución explícita → resultado guardado. |
| Análisis predeterminado (`10242ce`) | Describe el día sin exigir una propuesta; las hipótesis se exploran después. |
| Reproducción y continuidad (`63f302a`) | Reproduce los intervalos del CSV y distingue el intervalo entre intercambios. |
| Perfil experimental de bloqueo (`033038f`) | Compara 53C con metas provisionales de 60 segundos, presupuesto por carril y 80 % de cumplimiento. |
| Corrección visual de este reporte | Conserva el bloque RFID durante las consultas periódicas y muestra dos filas fijas, IDA y REGRESO. |

La causa del salto visual era el uso del estado de carga para retirar el contenido
en cada consulta automática. Ahora las actualizaciones conservan el contenido
visible; un fallo muestra un aviso sin retirar el último resultado disponible.
Cambiar de entorno o canal reinicia el panel para no mezclar fuentes.

El seguimiento 53C muestra lector 7 / IDA arriba y lector 8 / REGRESO abajo,
incluso antes de recibir eventos. La lectura siguiente reemplaza el estado
mostrado en su misma fila. El listado completo consultado queda en un desplegable
que conserva su apertura durante las actualizaciones. No se eliminan lecturas.
El componente de estados se comparte con la reproducción del nuevo laboratorio,
por lo que allí también aparecen los dos sentidos en filas fijas.

## Qué contiene un ensayo

El archivo `tools/observaciones_53c_20261106.preparadas.csv` contiene 20 eventos
RFID que describen 10 intercambios exteriores: cinco por sentido. Cada intercambio
tiene un INICIO y un FIN. Por tanto, 20 lecturas no representan 20 ensayos ni
20 viajes completos de ruta acreditados. Un envío del archivo es un ensayo.
El CSV no separa abordaje y desabordaje: registra su intercambio conjunto.

`--speed 1 --live` conserva los intervalos y desplaza el primer evento a la hora
actual; el histórico queda en el día correspondiente a los nuevos instantes.
`--speed 60`, sin `--live`, acelera el envío y conserva las fechas originales.
Un canal exclusivo y un `--run-id` nuevo permiten identificar cada repetición.

## Métricas predeterminadas y límites de interpretación

- Duración individual: FIN − INICIO. Hasta 60 segundos inclusive cumple; más de
  60 segundos genera alerta.
- Bloqueo acumulado por carril: unión de intervalos dentro del día, sin duplicar
  solapamientos. Presupuesto experimental: número de intercambios × 60 segundos.
- Cumplimiento: al menos 80 % de los intercambios evaluables dentro de 60 segundos.
- Cada carril debe satisfacer ambos criterios y tener evidencia completa.
  Datos incompletos impiden calificarlo; un sentido no compensa al otro.
- La suma de ambos sentidos se expresa en minutos-carril. No equivale al tiempo
  de una interrupción única de toda la circulación.
- Exceso individual acumulado: suma de max(0, duración − 60 segundos).
- El intervalo desde un FIN hasta el INICIO siguiente tiene un umbral secundario
  de cinco minutos: >=5 minutos alerta. No se suma como bloqueo del tráfico.

Supuesto declarado por el responsable del proyecto: cada intercambio ocupa
completamente su carril, y los dos lectores corresponden a sentidos opuestos.
Para PRUEBA se asume una jornada de demostración completa; esto no acredita
cobertura empírica de todo el día. No se duplicaron registros para ampliar la muestra.

Las metas son de prueba y no límites legales ni parámetros validados de la
terminal. Al no contar con datos coordinados con la terminal, se requiere
calibración y validación antes de usar los resultados en decisiones operativas.
La evaluación no demuestra por sí sola retrasos de vehículos, longitud de cola,
pérdidas económicas ni la eficacia de una intervención propuesta.

## Auditoría y conservación de datos

El laboratorio captura lecturas y contexto en `tbl_laboratorio_casos` y guarda
cada ejecución en `tbl_laboratorio_ejecuciones`. Conserva evidencia, parámetros,
versión de cálculo y huella SHA-256. Los triggers bloquean UPDATE y DELETE en esas
tablas. El análisis no reescribe las lecturas RFID ni los resultados anteriores;
para aplicar metas nuevas se crea otra ejecución. Estas protecciones del flujo
no representan inmunidad frente a manipulación administrativa directa de la base.

El detalle exportable permite contrastar las duraciones con sus IDs de lecturas,
recalcular porcentajes y comprobar la unión de intervalos por carril.

## Estado de las pruebas y verificación

**Las pruebas con los datos de 53C fueron exitosas, según lo reportado por el
usuario responsable del proyecto.** El usuario revisó los resultados y consideró
adecuado su contenido; detectó los problemas visuales corregidos en este cambio.

Este reporte no presenta ese resultado como una validación numérica independiente:
no se adjuntaron aquí exportaciones, capturas ni cálculos independientes del ensayo.
El éxito funcional informado tampoco valida empíricamente los umbrales.

En esta corrección se completó la compilación de producción del frontend
(`npm run build`). Vite mantiene un aviso de tamaño del paquete JavaScript
superior a 500 kB; la compilación terminó correctamente. No se ejecutaron pruebas
automatizadas, nuevas inyecciones RFID ni comprobaciones visuales en navegador,
conforme a la instrucción de dejar las pruebas de uso al usuario.

## Pendientes explícitos

1. Reorganizar los apartados de resultados y explicar mejor su propósito; queda
   pendiente por indicación del usuario, sin cambios en esta entrega.
2. Confirmar visualmente la estabilidad del panel con un nuevo envío en tiempo real.
3. Adjuntar la exportación auditable del ensayo exitoso y contrastar los números
   con las lecturas originales, separando validación aritmética de calibración real.
4. Si se requiere certificar ausencia de regresiones operativas, comprobar el
   acceso y ejecución del simulador anterior y conservar esa evidencia.
