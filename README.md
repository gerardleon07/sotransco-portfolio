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
