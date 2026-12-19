# Administración de la terminal

Configuración abre en **Configuración general**. Sus cuatro botones muestran los
ajustes debajo: general, accesos, datos y seguridad. Solo las cuentas administradoras
pueden acceder a estas pantallas o a las API `/api/settings/**`.

## Configuración global

El nombre y la URL HTTPS del logotipo se aplican al login y a la navegación. Dejar
el logotipo vacío conserva el símbolo de autobús. Los cambios se reflejan de inmediato
en el navegador que guarda y en hasta 30 segundos en los demás navegadores abiertos.

La zona horaria IANA se aplica a la presentación de fechas y relojes. No cambia los
instantes guardados ni el reloj lógico de simulación. El idioma selecciona formatos
regionales `es-SV` o `en-US`; los textos de la interfaz siguen en español.

Mantenimiento bloquea el login y las API operativas de cuentas no administradoras.
Los administradores conservan acceso para desactivarlo. Logout y consulta de la propia
sesión siguen disponibles. La recepción RFID con su autenticación independiente continúa.

## Usuarios y permisos

Las cuentas pueden crearse, consultarse, editarse y suspenderse. Se mantienen los roles
existentes: administrador, conductor y dueño (mostrado como cliente / propietario).
No se eliminan físicamente usuarios para preservar sus referencias y auditoría.
Los identificadores de usuario son inmutables; los nombres visibles sí se pueden editar.

Las contraseñas se almacenan con BCrypt y nunca se devuelven en respuestas ni auditoría.
Se requieren al menos 12 caracteres y como máximo 72 bytes UTF-8. Suspender, cambiar
el rol o cambiar la contraseña revoca las sesiones existentes de la cuenta. Una cuenta
no puede suspenderse a sí misma ni cambiar su propio rol. Debe quedar un administrador activo.

Los permisos de los roles no administradores se aplican en cada solicitud autenticada
operativa: leer (`GET`/`HEAD`), crear/editar (solicitudes de escritura) y eliminar (`DELETE`).
No crean nuevos endpoints ni conceden acceso administrativo. Los permisos del administrador
son fijos. La migración conserva los permisos operativos previos de los roles existentes;
el administrador puede restringirlos desde la tabla. Cambiar permisos afecta también a
las sesiones que ya estaban abiertas.

## Datos y auditoría

Gestión de datos conserva autobuses, lectores, andenes, conductores y parámetros. La
tabla de registros y el formulario están separados. Se mantienen las restricciones
operativas del catálogo: simulador detenido, versiones y recorridos observados cerrados.

Seguridad y logs consulta los últimos 100 cambios, mostrando actor, entidad, fecha,
valor anterior y valor posterior. Incluye las nuevas operaciones de configuración,
usuarios y permisos. No depende de que el simulador esté disponible.

## Persistencia y despliegue

Al iniciar el backend se agregan de forma idempotente `activo` y `version` a `usuarios`,
y se crean `tbl_config_global` y `tbl_roles_permisos` sin eliminar datos existentes.
Las escrituras administrativas y su auditoría son atómicas y comprueban la versión
para rechazar cambios obsoletos con HTTP 409. La base SQLite debe permanecer en el
volumen persistente habitual.

Desplegar backend y frontend juntos para habilitar los nuevos formularios. Endpoints:

- `GET /api/configuracion-publica`: identidad y formatos para el login, sin credenciales.
- `GET/PUT /api/settings/global`.
- `GET/POST /api/settings/usuarios`; `PUT /api/settings/usuarios/{id}`.
- `GET /api/settings/roles`; `PUT /api/settings/roles/{rol}`.
- `GET /api/settings/auditoria`: historial existente y nuevos cambios.

## Verificación

`AdministracionBackendTest` comprueba suspensión y revocación, contraseñas,
protección del administrador, conflictos de versión, permisos en el filtro,
mantenimiento, persistencia y rechazo de ajustes inválidos. Ejecutar Maven con JDK 21
y una base SQLite de prueba aislada mediante `-Dsotransco.sqlite.url=jdbc:sqlite:/tmp/pruebas.db`.
