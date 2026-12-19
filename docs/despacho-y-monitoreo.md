# Monitoreo y órdenes de operación real

## Interfaz

El dashboard prioriza vigencia y ocupación; las posiciones sin confirmación aparecen primero. Los KPI son secundarios y compactos. No hay alturas fijas ni scroll anidado en el monitor móvil. El historial completo está en Monitoreo RFID, con páginas de 50 eventos y cursor por orden de recepción. Actualizar recientes vuelve a la primera página; no se acumulan todas las páginas en memoria.

Las acciones reales se encuentran en Despacho real, en el dashboard y Control de Bahías. Seleccionar unidad mantiene ubicación, última lectura, destino, motivo y confirmación juntos. En simulación, Registrar llegada se ubica antes del selector y seleccionar una unidad dirige el foco a su ficha.

## Contrato de despacho

- GET /api/despacho: snapshot coherente, revisión, unidades observadas, destinos compatibles y órdenes pendientes + 50 recientes.
- POST /api/despacho/ordenes: commandId, busId, accion (REASIGNAR o LIBERAR_EXTERIOR), destino (solo reasignación), motivo y expectedVersion.
- GET /api/despacho/ordenes/{commandId}: consulta del resultado ante timeout.
- POST /api/despacho/ordenes/{commandId}/cancelar: cancelación idempotente de una orden pendiente.

La lectura exige sesión; emitir/cancelar exige ROLE_ADMIN, el rol administrativo existente. La identidad del actor proviene de la sesión del servidor. La misma identidad de comando con el mismo contenido devuelve el resultado conservado; otro contenido produce 409. El navegador conserva una orden de resultado incierto en sessionStorage y permite consultar o reenviar exactamente la misma petición.

Las decisiones usan la ocupación REAL y el catálogo compartido de compatibilidad, capacidad y estado. Se comprueban versión, vigencia, unidad activa, servicio/descanso en curso, ruta y destino activo. Una orden pendiente reserva capacidad de destino y una unidad no puede tener dos pendientes. La reserva se serializa en la misma transacción que la validación. Se limita a 128 órdenes pendientes para acotar la consulta y las reservas.

Los estados son PENDIENTE, RECHAZADA, CONFIRMADA, DESVIADA y CANCELADA. Las negativas de negocio quedan registradas con motivo; los errores de autenticación/estructura usan los códigos HTTP correspondientes. La orden almacena autor, motivo, origen, destino, recorrido, timestamps y lectura que la confirma. La cancelación almacena su actor en el detalle y no borra el registro.

Una orden no altera tbl_estado_observado. La lectura RFID REAL aplicada, del mismo recorrido y posterior a la creación de la orden, confirma entrada al destino o salida de la posición exterior. Un movimiento distinto cierra la orden como DESVIADA. Una lectura de PRUEBA o una mera DETECCION no confirma movimientos. La confirmación y la observación se guardan en la misma transacción.

El operador debe coordinar físicamente el movimiento con el conductor. No hay mensajería a conductores, barreras ni actuadores integrados. MotorSED conserva su entorno de simulación; las decisiones reales usan la proyección RFID y el catálogo compartido, sin inyectar hechos físicos ficticios en el simulador ni presentar sus predicciones como autorizaciones reales. Las órdenes sin confirmación requieren revisión o cancelación explícita.

## Consultas y límites

El panel real usa cinco SELECT por snapshot independientemente del número de posiciones, frente a 2A+3 tras añadir vigencia (19 para ocho posiciones; la versión original sin vigencia también consultaba por posición). Ocupación y última lectura se agrupan en bloque. Índices parciales y por canal/orden apoyan vigencia, posiciones y paginación.

El polling del panel pasa a 3 segundos en pantallas que lo utilizan; en segundo plano, al menos 10 segundos. Se suspende al navegar a otros módulos. El historial se consulta al cambiar de página o actualizar, sin polling continuo.

La cola de simulación acepta 128 tareas pendientes y responde 503 si está llena. La bitácora en memoria y snapshots conserva los últimos 100 hitos; los hitos persistidos permanecen en SQLite. El replay se limita a 10000 movimientos confirmados por sesión y exige iniciar otra sesión al alcanzar ese límite, sin truncar silenciosamente la historia necesaria para restaurar el motor.

## Validación

Pruebas de integración con bases temporales: ráfaga RFID, permisos, reenvío idempotente, conflicto de identidad, revisión antigua, ruta incompatible, reserva de capacidad, cancelación, reasignación confirmada por RFID y liberación exterior que conserva ocupación hasta la salida observada. Paginación estable aunque se inserten nuevos eventos.

Chromium con API ficticia en 390, 768 y 1440 px, claro y oscuro: sin scroll horizontal, consulta de resultado tras respuesta perdida sin segundo POST y navegación a la segunda página del historial. No equivale a una prueba de sensores/conductores reales.

Medición local aislada: 200 consultas después de 30 de calentamiento, ocho posiciones sin historial acumulado; p50 0,515 ms y p95 0,767 ms. No mide red, flota, históricos grandes ni concurrencia de clientes. No justifica una garantía de capacidad de producción.
