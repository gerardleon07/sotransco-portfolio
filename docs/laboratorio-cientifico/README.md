# Laboratorio de jornadas · método jornada-1.0.0

Flujo aprobado: histórico → copia del día completo → selección de rutas → criterios
 y condiciones → ejecución explícita → resultado persistido y propuesta.

El menú Simulador abre el nuevo laboratorio. El componente VistaSimulador y sus
endpoints anteriores se conservan sin cambios, tras un acceso separado. Llevar un
día del histórico **no ejecuta** un experimento: captura una copia inmutable.
La selección global REAL/PRUEBA y canal filtra el historial del nuevo laboratorio.

## Evidencia y persistencia

POST /api/laboratorio/casos captura las lecturas del día civil [00:00,24:00) en
America/El_Salvador, incluidas las no aplicadas y anomalías, su catálogo y el
contexto previo de los recorridos del día que empezaron en terminal antes de
medianoche. No se inventa un estado inicial anterior sin eventos suficientes.
Hay un límite explícito de 100000 lecturas y 100000 de contexto por caso.

POST /api/laboratorio/ejecuciones recibe solo el ID de un caso, las rutas y las
condiciones declaradas. El servidor recupera y verifica la copia; no acepta del
cliente lecturas ni métricas calculadas. La identidad se obtiene de la sesión.
Los resultados se escriben en tablas nuevas, sin modificar tablas RFID, estado
observado, órdenes ni sesiones del motor anterior. No hay rutas de edición o
borrado. Triggers SQLite impiden UPDATE/DELETE de casos y ejecuciones.

Las copias y documentos tienen SHA-256 sobre el JSON exacto guardado, incluido en
la exportación como snapshotCanonico/documentoCanonico. Ejemplo de verificación:
`sha256(snapshotCanonico.encode('utf-8')).hexdigest() == caso.huella`.
Las huellas detectan alteraciones y los triggers protegen el flujo de la app;
no son firmas externas ni protegen frente a un administrador de base de datos
que elimine deliberadamente los controles. Las copias de seguridad del disco
siguen siendo necesarias. Los errores inesperados del cálculo se guardan como
FALLIDO; las peticiones inválidas devuelven 4xx sin ejecutar.

## Alcance científico

Las bases recibidas se conservan en criterios-aprobados.md. No se han aportado
las versiones vigentes de los capítulos II y III; la UI expresa esa limitación.
Se distingue visita a recurso de recorrido completo de terminal, permanencia en
posición de servicio de pasajeros y espera de autobús de espera de pasajeros.
Muestras inexistentes se expresan como n=0 y valor nulo, nunca como cero observado.
La desviación muestral necesita al menos dos valores. La regularidad disponible
usa inicios de visita por ruta y sentido exterior identificado; no los etiqueta
como llegadas medidas. No se calcula retraso sin horarios ni beneficio económico.

## Comparación implementada

Motor determinista FCFS por recurso compatible, con unidades de capacidad separadas,
recalcula inicios, esperas y finales. Incluye las rutas que compiten por los recursos
de las rutas elegidas y conserva la identidad del autobús entre visitas. El mismo
autobús no puede atender dos visitas al mismo tiempo; su indisponibilidad se informa
aparte de la espera por recurso. Los empates se resuelven por ID de visita estable.
No hay aleatoriedad ni semillas en esta versión.

- Base modelada: llegadas explícitas y duraciones observadas de ocupación del recurso.
- Mayor exigencia: mismas llegadas; factor declarado de duración de 1 a 2.
- Medida bajo mayor exigencia: mismo estrés, con 0 a 5 unidades adicionales en un
  recurso del alcance. Es una hipótesis de capacidad, pendiente de viabilidad física,
  seguridad, costo y aprobación operativa, no una recomendación de construir un andén.

Para exteriores sin llegada explícita es necesario declarar la hipótesis de que el
inicio observado sea una llegada modelada. Esta hipótesis no demuestra espera cero
observada. Las coincidencias construidas de las fichas no prueban competencia real.
Se suponen recursos disponibles en todo el horizonte común de 1440 minutos: se
informa como condición hipotética, no como horario operativo documentado.
El servicio no se reduce para producir mejoras.

El modelo se bloquea si faltan llegadas/cierres/duraciones positivas, hay recursos
incompatibles, recorridos con varias etapas o recursos en tándem sin reglas físicas
verificadas. Se conserva el análisis descriptivo con estado EVIDENCIA_INSUFICIENTE.
No se excluyen visitas incompletas para reducir artificialmente la demanda.

Se comparan completados/pendientes bajo el mismo horizonte; la cola media incluye
la integral de la espera de quienes aún no terminaron. Las medias de espera de
completados se identifican como tales. La recomendación exige mejora estricta de
espera acumulada sin disminuir completados ni empeorar la espera/atención de otra
ruta competidora. Los casos sin mejora son empate o evidencia no favorable.
La comparación principal es medida frente a mayor exigencia, no frente a una
base con condiciones diferentes.

TCQSM segunda edición, parte 4, p. 4-9 se usa solo como referencia de diseño,
con perfil y contexto declarados. Sin perfil no se adjudica una categoría. Los
indicadores de espera, servicio, utilización y regularidad carecen de umbral local
verificado: no se les asignan etiquetas universales de bueno/malo ni óptimo global.

## Verificación

AnalisisCientificoTest cubre espera exterior desconocida, competencia entre rutas,
cola temporal, pendientes en horizonte común, utilización ≤100 %, visitas incompletas
y bloqueo de tándem. TelemetriaStressTest recorre captura→análisis→persistencia,
comprueba separación de canales, triggers de inmutabilidad y que las filas RFID
sean exactamente iguales antes y después de ejecutar.

## Análisis predeterminado y propuestas opcionales · jornada-1.1.0

El flujo inicial ya no pide condiciones hipotéticas. El paso 2 es informativo:
explica las fórmulas predeterminadas y la disponibilidad de datos en las rutas
seleccionadas. «Analizar día» envía caso y rutas, sin condiciones; el servidor
aplica criterios predeterminados y guarda un registro `ANALISIS_DIA`.
No se simulan cambios de duración/capacidad ni se infieren llegadas en esta acción.
Las carencias de un indicador no impiden analizar los demás. Un diagnóstico con
visitas medibles se completa aunque no sea posible calcular espera o retraso.

El resultado muestra por indicador `DESCRIPTIVO` (hallazgo observado con muestra)
o `NO_EVALUABLE` (evidencia insuficiente). Sin umbrales locales verificados no se
inventan categorías de óptimo ni se asigna automáticamente un perfil TCQSM. Las
métricas generales del día se distinguen de los indicadores de rutas seleccionadas.

Después del diagnóstico, «Evaluar propuesta de mejora» abre, opcionalmente, el
formulario de hipótesis. Guarda una nueva ejecución `PROPUESTA`, con el ID del
análisis de origen. El servidor comprueba que conserve el caso y las rutas de ese
análisis. El resultado original y las lecturas permanecen inmutables. El historial
distingue diagnósticos y propuestas y permite volver al análisis de origen.
Las ejecuciones anteriores mantienen su documento y resultado originales.

## Meta experimental 53C y reproducción · jornada-1.2.0

El usuario define 5 minutos como umbral inicial del intervalo entre visitas 53C.
Se guarda el umbral elegido con cada análisis: menor al umbral está dentro del
objetivo; igual o mayor dispara una advertencia de posible afectación. No es un
límite normativo ni prueba por sí mismo pérdida de rendimiento.
El CSV disponible permite medir fin de intercambio exterior a inicio del siguiente,
por lector y sentido; no demuestra llegada/salida de andén ni desembarque separado.
Se reportan solapamientos y cierres faltantes sin convertirlos en intervalos válidos.

El reproductor del laboratorio recorre la copia guardada a 1×, 10× o 60×, con pausa
 y reinicio, sin enviar lecturas. El reloj se detiene al terminar el archivo.
Para una reproducción HTTP nueva con el reloj actual, usar un canal y un run-id nuevos:

```bash
python tools/rfid_replay.py tools/observaciones_53c_20261106.preparadas.csv \
  --url http://localhost:8080/api/rfid/pruebas \
  --key "$RFID_KEY" --speed 1 --live \
  --canal demo53c-001 --run-id demo53c-001
```

Seleccionar ese mismo canal en el modo global de pruebas. `--canal` ahora reemplaza
el canal del CSV cuando se proporciona; omitirlo conserva el canal del archivo.
`--live` mueve el primer evento a ahora y mantiene los intervalos; requiere velocidad
1 y es incompatible con `--rebase-now` (que ancla el último evento a ahora).
`--speed 60` acelera un minuto a un segundo; 0 envía sin pausas. El envío usa plazos
monotónicos para no sumar cada latencia HTTP a todos los intervalos siguientes.
Los reintentos y las demoras de red pueden retrasar la recepción; se conservan los
instantes programados. Ninguna opción cambia el archivo original.
El panel RFID consulta cada segundo; conserva la evidencia histórica separada de
una nueva sesión. Un fin sin siguiente inicio es falta de nueva observación, no
confirmación física de que la posición siga libre.

## Perfil experimental 53C · jornada-1.3.0

Los análisis nuevos aplican automáticamente el perfil `53C-bloqueo-experimental-1`.
Los resultados anteriores permanecen inmutables: para usar estas metas se debe
iniciar un nuevo análisis del caso histórico.

- Duración por intercambio: FIN menos INICIO; hasta 60 segundos inclusive cumple.
- Presupuesto por lector/carril: número de intercambios registrados × 60 segundos.
- Cumplimiento mínimo: 80 % de los intercambios evaluables duran como máximo 60 segundos.
- Un carril cumple solamente si satisface presupuesto y porcentaje, con todos
  sus intervalos completos y sentido conocido. Los incompletos impiden calificarlo.
- Bloqueo acumulado: unión de intervalos por lector, recortados al día civil;
  los solapamientos no se suman dos veces. IDA y REGRESO se evalúan por separado.
- El total entre carriles se expresa en minutos-carril, no en duración de una
  interrupción simultánea de toda la circulación.
- Exceso individual: suma de max(0, duración en segundos − 60). Puede diferir
  del exceso de bloqueo acumulado porque representa otra magnitud.
- El intervalo de cinco minutos entre fin e inicio siguiente se conserva como
  indicador secundario de continuidad; no representa tiempo de tráfico detenido.

Supuesto declarado por el usuario: durante todo el intercambio se bloquea el
carril correspondiente y ambos sentidos disponen de lectores independientes.
En PRUEBA se asume una jornada completa de demostración; no se acredita que las
observaciones cubran el día real. No se duplican lecturas ni se alteran los datos
operativos. Estas metas no proceden de mediciones coordinadas con la terminal:
son parámetros de ensayo pendientes de calibración y validación operativa.
La corrección de una fórmula no demuestra por sí sola la corrección de su
implementación ni una mejora real del tráfico.

### Monitoreo y comprobación posterior

La reproducción del caso y el seguimiento RFID muestran una alerta cuando un
intercambio en curso supera 60 segundos; el cierre muestra su duración registrada.
El resultado conserva el perfil, detalle por intercambio, IDs de lecturas,
duraciones, excesos, presupuesto y cumplimiento dentro del documento auditable.
Para la comprobación posterior, exportar el resultado y contrastar FIN−INICIO
contra las lecturas originales; contar duraciones <=60 s y dividir por evaluables;
unir intervalos por lector y comparar su duración con N×60 s. Con cinco registros,
el presupuesto es 300 s y se requieren al menos cuatro dentro de la meta.
La comparación usa milisegundos; el redondeo visual no decide el cumplimiento.
No se ha ejecutado esta comprobación numérica como parte de este cambio.
