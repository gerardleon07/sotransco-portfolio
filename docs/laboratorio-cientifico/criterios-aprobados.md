Puedes compartir esta especificación con tu agente:

**Objetivo de la evaluación**

El simulador debe utilizar días históricos para identificar pérdidas de tiempo y comparar medidas de coordinación entre rutas, posiciones, descansos y despachos. Se priorizará **reducir la espera por recursos**, sin disminuir los recorridos atendidos ni trasladar el problema a otras rutas. La permanencia, regularidad y utilización serán indicadores complementarios.

La mejora económica será potencial hasta disponer de ingresos, demanda y costos verificables.

**Documentos y bases disponibles**

- Capítulo II trabajado: simulación de eventos discretos, colas, estadística descriptiva, comparación de escenarios, reproducibilidad y evaluación de alternativas.
- Capítulo III trabajado: observación mediante fichas, variables y procesamiento de registros.
- Fichas del **06/11/2026**, conservando precisión, datos faltantes y secuencias observadas.
- Contrato de eventos y documentación técnica del sistema.
- TCQSM, segunda edición, parte 4, página 4-9: referencias de diseño para fallo de parada. Los valores se verificaron en esa edición; no deben atribuirse a la cuarta edición sin comprobarla. [onlinepubs.trb.org](https://onlinepubs.trb.org/onlinepubs/tcrp/docs/tcrp100/Part4.pdf?utm_source=chatgpt.com)

La implementación deberá contrastarse con las versiones vigentes de los capítulos, sin asumir que toda fórmula propuesta ya está incorporada al software.

**Indicadores y fórmulas**

Para cada visita \(i\), sean \(a_i\) la llegada al recurso, \(b_i\) el inicio del servicio y \(f_i\) su final:

| Indicador | Cálculo |
|---|---|
| Espera por recurso | \(W_i=b_i-a_i\) |
| Duración del servicio | \(S_i=f_i-b_i\) |
| Tiempo en el punto | \(T_i=f_i-a_i=W_i+S_i\) |
| Permanencia en terminal | Salida de terminal menos entrada |
| Retraso de salida | \(\max(0,\ salida_i-programada_i)\) |
| Intervalo entre servicios | \(h_i=a_i-a_{i-1}\), por ruta y sentido |
| Variabilidad de intervalos | \(CV_h=s_h/\bar h\), con \(\bar h>0\) |
| Utilización de un recurso | Tiempo ocupado / tiempo disponible |
| Fallo de parada | \(100\,N_{\text{llegadas sin posición compatible libre}}/N_{\text{llegadas}}\) |
| Cola media temporal | \(\frac{1}{T}\int_0^T Q(t)\,dt\) |
| Mejora relativa de un indicador que se desea reducir | \(100\,(I_{\text{base}}-I_{\text{alternativa}})/I_{\text{base}}\), si la base es positiva |

Se reportarán muestras, media, dispersión, máximos y recorridos incompletos. La espera de autobuses no deberá presentarse como espera de pasajeros.

**Rangos y criterios de aceptación**

| Indicador | Criterio |
|---|---|
| Fallo de parada | TCQSM: fuera del centro urbano, objetivo preferente de **2,5 %**, admitiendo hasta **7,5 %**; en centro urbano, rango de diseño de **7,5–15 %**. Elegir el perfil exige justificar el contexto. |
| Espera y permanencia | No contamos con un máximo universal verificado aplicable a toda la terminal. Evaluar reducción frente a la base, manteniendo demanda y restricciones. |
| Duración del servicio | Sin umbral universal de «bueno/malo». Una reducción necesita una medida operativa justificada; no debe recortarse arbitrariamente. |
| Cumplimiento de salida | Requiere horarios y tolerancias documentadas por el operador; de momento no están disponibles. |
| Regularidad | Comparar intervalos y variabilidad en servicios equivalentes. No asignar categorías normativas todavía. |
| Utilización | Para cada recurso individual, entre 0 y 100 %. El 100 % no es automáticamente deseable; no hay objetivo local verificado. |
| Recorridos completados | Reportar completados y pendientes bajo el mismo horizonte; una reducción de esperas no será suficiente si empeora la atención. |

Los porcentajes de fallo son **referencias técnicas de diseño, no límites legales salvadoreños ni una escala universal de calidad**. [onlinepubs.trb.org](https://onlinepubs.trb.org/onlinepubs/tcrp/docs/tcrp100/Part4.pdf?utm_source=chatgpt.com)

**Restricciones de la terminal**

- Mantener compatibilidad entre rutas, posiciones y sentidos según el catálogo vigente.
- Representar posiciones y capacidades por separado; los recursos compartidos deben incluir a todas las rutas que compiten por ellos.
- Considerar la disposición en tándem de 2A/2B mediante reglas físicas explícitas de acceso y salida.
- Mantener separados los puntos exteriores IDA y REGRESO y sus indicadores.
- Conservar la identidad del autobús entre visitas, asignando un recorrido distinto a cada una.
- No inventar entradas, horarios, tiempos de espera, pasajeros ni salidas faltantes.
- Tratar posiciones no identificadas, estados iniciales y coincidencias temporales construidas como supuestos.
- Incorporar descansos, maniobras y recursos adicionales únicamente cuando estén documentados o declarados como condiciones hipotéticas.

**Evaluación de alternativas**

Comparar configuración base, escenario de mayor exigencia y escenario con medida operativa bajo condiciones equivalentes. Si hay aleatoriedad, utilizar repeticiones reproducibles y semillas compartidas entre alternativas.

El motor deberá recalcular las esperas y salidas después de cada cambio. La recomendación mostrará **qué decisión se ensayó, cuánto mejoró o empeoró cada indicador y qué rutas resultaron afectadas**. Su conclusión será «mejor alternativa entre las evaluadas», sin afirmar un óptimo global ni mejoras reales todavía no demostradas.