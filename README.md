# SOTRANSCO · Tiempos de operación en una terminal de autobuses

## Problema y objetivo

Cuando un autobús tarda en salir, el tiempo total en la terminal dice poco sobre dónde se produjo la demora.<br>
SOTRANSCO registra la llegada, el inicio y fin del abordaje y la salida de cada unidad.<br>
El equipo de despacho puede comparar esas etapas para decidir si conviene revisar la asignación de andenes, el abordaje o la autorización de salida.

**En el recorrido de prueba, el autobús permaneció 10 minutos en la terminal y dedicó 5 al abordaje.** Los otros 5 se repartieron entre la preparación previa y la salida. Para saber cuánto de ese tiempo se podría reducir, haría falta comparar más visitas con un objetivo operativo.

[Consultas SQL](sql/) · [Código Java](sotransco-backend/src/main/java/com/sotransco/telemetria/) · [Panel React](sotransco-frontend/src/) · [Simulación de escenarios](docs/laboratorio-cientifico/README.md)

## Preguntas de negocio resueltas con SQL

### 1. ¿Cuánto tiempo transcurre desde la llegada hasta el abordaje y desde su fin hasta la salida?

La [vista de visitas](sql/visitas.sql) agrupa las lecturas por entorno, canal, autobús y recorrido. Conserva las visitas con un único ciclo de abordaje completo y ordenado. La [consulta de terminal](sql/terminal.sql) convierte las diferencias de milisegundos a minutos.

```sql
SELECT recorrido_id,
       (inicio - llegada) / 60000.0 AS previo_min,
       (fin - inicio) / 60000.0 AS abordaje_min,
       (salida - fin) / 60000.0 AS posterior_min,
       (salida - llegada) / 60000.0 AS total_min
FROM visitas
WHERE entorno = 'PRUEBA' AND canal = 'tesis-2026'
ORDER BY llegada, recorrido_id;
```

![Resultados de SQLite para el recorrido 001. Tres minutos antes del abordaje, cinco de abordaje y dos después. Total de diez minutos.](docs/sql/terminal.png)

**¿Cuánto fue espera explícita?** De los 3 minutos previos, el [registro de eventos](tools/escenario_tesis.csv) marca 2 como espera, entre las 06:00:30 y las 06:02:30 UTC. El minuto restante incluye el tiempo anterior a la espera y el paso de la entrada al andén al inicio del servicio. Atribuir los 3 minutos a la cola sobreestimaría la espera.

### 2. ¿En qué sentido de la ruta 53C dura más el intercambio de pasajeros?

La [consulta de la ruta 53C](sql/exterior.sql) empareja el inicio y el fin de cada intercambio exterior por lector, autobús y recorrido. En esta jornada, el lector 7 corresponde a ida y el 8 a regreso. Este fragmento resume los pares válidos en segundos.

```sql
SELECT sentido, COUNT(*) AS visitas,
       ROUND(AVG(duracion_ms) / 1000.0, 2) AS media_s,
       ROUND(MAX(duracion_ms) / 1000.0, 2) AS maximo_s
FROM intercambios
WHERE duracion_ms >= 0
GROUP BY sentido
ORDER BY sentido;
```

![Resultados de SQLite para cinco visitas por sentido. La ida promedia 58,76 segundos y el regreso 63,60.](docs/sql/exterior.png)

**El regreso promedió 4,84 segundos más que la ida.** En las [diez visitas observadas](tools/observaciones_53c_20261106.preparadas.csv), el máximo de regreso llegó a 105,49 segundos. Antes de ajustar frecuencias convendría comprobar si esos intercambios largos se repiten en otras jornadas. El punto exterior mide el intercambio completo de pasajeros, sin distinguir abordaje de desembarque.

## Arquitectura del dato

1. **Captura.** Un lector RFID identifica la unidad mediante su etiqueta. Un dispositivo o el [reproductor de CSV](tools/rfid_replay.py) envía al [controlador de Spring Boot](sotransco-backend/src/main/java/com/sotransco/telemetria/rfid/web/RfidController.java) el identificador del mensaje, lector, etiqueta, instante y tipo de evento. Los eventos de servicio indican además la fase.
2. **Validación.** [RfidBackend](sotransco-backend/src/main/java/com/sotransco/telemetria/rfid/aplicacion/RfidBackend.java) vincula la etiqueta con un autobús y el lector con una posición. Valida la secuencia y distingue los reintentos de los mensajes nuevos mediante el entorno, dispositivo e identificador del mensaje.
3. **Persistencia y análisis.** Java 21 escribe con JDBC en [SQLite](sotransco-backend/src/main/java/com/sotransco/telemetria/infraestructura/sqlite/EsquemaBackend.java). La tabla `tbl_rfid_recibidas` distingue el instante observado de la hora de recepción. Las consultas usan `instante_ms` para que el retraso de red no altere la duración y filtran por `aplicada = 1` y `anomalia IS NULL`.

## Reproducir las tablas

Desde la raíz del repositorio, con Python 3.9 o posterior y su biblioteca estándar, ejecuta

```bash
python3 tools/demo_sql.py
```

El [script](tools/demo_sql.py) carga 28 eventos en SQLite en memoria y ejecuta los archivos de [sql/](sql/). Usa un recorrido sintético y una jornada exterior con identificadores de prueba. Para aislar el cálculo, usa la etiqueta como identificador de unidad y considera aplicadas las lecturas de los CSV. Las capturas muestran el resultado de esa ejecución local. La demo no requiere servidor, credenciales, base operativa ni lectores físicos.

## Cómo recorrer el código

El backend Java se organiza por funcionalidad. Para seguir una lectura desde el dispositivo hasta el panel, empieza por el módulo [RFID](sotransco-backend/src/main/java/com/sotransco/telemetria/rfid/). Este diagrama muestra el flujo de datos.

```mermaid
flowchart LR
    A["Lector serial"] --> C["Lectura"]
    B["API REST de RFID"] --> C
    C --> D["RfidBackend"]
    D --> E["Reglas de intercambio"]
    E --> D
    D --> F[("SQLite")]
    F --> G["ConsultasRfid"]
    G --> H["API de observaciones"]
    H --> I["Panel React"]
```

| Pregunta de revisión | Punto de entrada |
| --- | --- |
| ¿Qué impide cerrar el intercambio de otra unidad o visita? | [Registro de la lectura por unidad](sotransco-backend/src/main/java/com/sotransco/telemetria/rfid/aplicacion/RfidBackend.java) y [reglas de recorrido y posición](sotransco-backend/src/main/java/com/sotransco/telemetria/rfid/dominio/ReglasIntercambio.java) |
| ¿Cómo se evita contar dos veces un reintento? | [Transacción de escritura](sotransco-backend/src/main/java/com/sotransco/telemetria/infraestructura/sqlite/SqlBackend.java) y [pruebas concurrentes](sotransco-backend/src/test/java/com/sotransco/telemetria/integracion/TelemetriaStressTest.java) |
| ¿Dónde se calculan los indicadores del panel? | [Consultas RFID](sotransco-backend/src/main/java/com/sotransco/telemetria/rfid/aplicacion/ConsultasRfid.java) y [métricas de operación](sotransco-backend/src/main/java/com/sotransco/telemetria/metricas/aplicacion/MetricasBackend.java) |
| ¿Cómo se simula un recorrido? | [Motor de eventos discretos](sotransco-backend/src/main/java/com/sotransco/telemetria/simulacion/dominio/MotorSED.java) y [laboratorio de escenarios](sotransco-backend/src/main/java/com/sotransco/telemetria/laboratorio/aplicacion/) |
| ¿Cómo se muestran los resultados? | [Pantallas por funcionalidad](sotransco-frontend/src/features/), [componentes compartidos](sotransco-frontend/src/ui/) y [cliente HTTP](sotransco-frontend/src/api/http.js) |

Los paquetes de dominio y concurrencia se pueden probar sin Spring ni SQLite. En acceso, [ConsultaUsuarios](sotransco-backend/src/main/java/com/sotransco/telemetria/acceso/aplicacion/ConsultaUsuarios.java) define la búsqueda que implementa [UsuarioDAO](sotransco-backend/src/main/java/com/sotransco/telemetria/acceso/sqlite/UsuarioDAO.java). La separación es gradual. Algunos servicios, como el registro RFID, aún coordinan SQL directamente para mantener la deduplicación y la actualización de estado en una sola transacción.

## Ejecutar la aplicación localmente

El backend requiere JDK 21 y Maven. En Bash, configura un administrador inicial con una contraseña de al menos 12 caracteres. La aplicación crea la base SQLite local. Activa los datos de prueba solo en una instalación de desarrollo.

```bash
cd sotransco-backend
export SOTRANSCO_ADMIN_INICIAL_USUARIO=admin_demo
read -rsp 'Contraseña inicial: ' SOTRANSCO_ADMIN_INICIAL_PASSWORD
echo
export SOTRANSCO_ADMIN_INICIAL_PASSWORD
export SOTRANSCO_DATOS_PRUEBA=true
mvn spring-boot:run
```

En otra terminal, desde la raíz, inicia el panel con Node.js 22.13 o posterior de la serie 22 y npm.

```bash
cd sotransco-frontend
npm ci
npm run dev
```

Abre la dirección local que imprime Vite. El panel apunta a `http://localhost:8080` por defecto. Para cambiarla, define `VITE_API_URL` siguiendo [.env.example](sotransco-frontend/.env.example). Las variables `VITE_*` son visibles en el navegador. Mantén las claves de integración en el servidor y consulta la [guía RFID](docs/rfid-ingestion.md) antes de habilitar la recepción.

## Comprobar los cambios

Desde la raíz, con las dependencias del frontend instaladas, ejecuta los mismos controles que define el [flujo de calidad](.github/workflows/calidad.yml).

```bash
python3 tools/test_demo_sql.py
bash tools/formato-java.sh --check
mvn -B -ntp -f sotransco-backend/pom.xml test
cd sotransco-frontend
npm run format:check
npm run lint
npm run build
```

[ArchUnit](sotransco-backend/src/test/java/com/sotransco/telemetria/ArquitecturaTest.java) comprueba la independencia del dominio y evita el uso directo de JDBC en controladores. Las pruebas de integración usan un puerto temporal y datos aislados. Las pruebas de SQL verifican las cifras del README y descartan cierres inválidos.

Para aplicar el formato usa `bash tools/formato-java.sh --write` desde la raíz y `npm run format` desde el frontend. El script de Java usa Bash, curl y sha256sum. Descarga Google Java Format en la primera ejecución y verifica su suma de comprobación.
