import { useCallback, useEffect, useRef, useState } from 'react';
import { apiJSON } from '../../api/http.js';

const ROLES = {
  ROLE_ADMIN: 'Administrador',
  ROLE_CONDUCTOR: 'Conductor',
  ROLE_DUENO: 'Cliente / propietario',
};
const ENDPOINTS = { general: 'global', usuarios: 'usuarios', roles: 'roles' };
const normalize = (mode, value) =>
  mode === 'general'
    ? { ...value, mantenimiento: Boolean(value.mantenimiento) }
    : mode === 'usuarios'
      ? { ...value, activo: Boolean(value.activo), password: '' }
      : {
          ...value,
          leer: Boolean(value.leer),
          editar: Boolean(value.editar),
          eliminar: Boolean(value.eliminar),
        };

export function AdminSettingsForms({ mode, usuario, onEditorState }) {
  const [rows, setRows] = useState([]);
  const [draft, setDraft] = useState(null);
  const [base, setBase] = useState(null);
  const [busy, setBusy] = useState(true);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [search, setSearch] = useState('');
  const [blocked, setBlocked] = useState(false);
  const mounted = useRef(false);
  const lock = useRef(false);
  const endpoint = `/api/settings/${ENDPOINTS[mode]}`;
  const dirty = Boolean(draft && JSON.stringify(draft) !== JSON.stringify(base));
  const read = useCallback(async () => {
    const data = await apiJSON(endpoint);
    if (mode !== 'general' && !Array.isArray(data))
      throw new Error('No se pudo interpretar la respuesta del servidor.');
    if (!mounted.current) return;
    setRows(mode === 'general' ? [] : data);
    const initial = mode === 'general' ? normalize(mode, data) : null;
    setDraft(initial);
    setBase(initial);
    setBlocked(false);
  }, [endpoint, mode]);
  useEffect(() => {
    mounted.current = true;
    lock.current = true;
    read()
      .catch((e) => {
        if (mounted.current) setError(e.message);
      })
      .finally(() => {
        if (mounted.current) {
          setBusy(false);
          lock.current = false;
        }
      });
    return () => {
      mounted.current = false;
    };
  }, [read]);
  useEffect(() => {
    onEditorState?.({ dirty, busy });
  }, [dirty, busy, onEditorState]);
  useEffect(() => () => onEditorState?.({ dirty: false, busy: false }), [onEditorState]);
  useEffect(() => {
    const before = (e) => {
      if (dirty || busy) {
        e.preventDefault();
        e.returnValue = '';
      }
    };
    window.addEventListener('beforeunload', before);
    return () => window.removeEventListener('beforeunload', before);
  }, [dirty, busy]);
  function canDiscard() {
    return !dirty || window.confirm('Hay cambios sin guardar. ¿Descartarlos?');
  }
  function select(row) {
    if (lock.current || !canDiscard()) return;
    const value = normalize(mode, row);
    setDraft(value);
    setBase(value);
    setError('');
    setMessage('');
  }
  function change(key, value) {
    setDraft((d) => ({ ...d, [key]: value }));
  }
  async function reload() {
    if (lock.current || !canDiscard()) return;
    lock.current = true;
    setBusy(true);
    setError('');
    setMessage('');
    try {
      await read();
    } catch (e) {
      setError(e.message);
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function save(event) {
    event.preventDefault();
    if (lock.current || !dirty || blocked) return;
    if (
      mode === 'usuarios' &&
      base?.activo &&
      !draft.activo &&
      !window.confirm('¿Suspender esta cuenta? Sus sesiones se cerrarán.')
    )
      return;
    if (
      mode === 'general' &&
      !base.mantenimiento &&
      draft.mantenimiento &&
      !window.confirm(
        '¿Activar mantenimiento? Solo los administradores podrán operar hasta que lo desactives.',
      )
    )
      return;
    lock.current = true;
    setBusy(true);
    setError('');
    setMessage('');
    try {
      const suffix =
        mode === 'usuarios' && draft.id ? `/${draft.id}` : mode === 'roles' ? `/${draft.rol}` : '';
      await apiJSON(endpoint + suffix, {
        method: mode === 'usuarios' && !draft.id ? 'POST' : 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(draft),
      });
      if (!mounted.current) return;
      if (mode === 'general') window.dispatchEvent(new Event('sotransco-config-updated'));
      await read();
      if (mounted.current) setMessage('Cambios guardados y registrados en la auditoría.');
    } catch (e) {
      if (mounted.current) {
        setError(e.message);
        if (!e.status || e.status >= 500 || e.status === 409) setBlocked(true);
      }
    } finally {
      if (mounted.current) {
        setBusy(false);
        lock.current = false;
      }
    }
  }
  const self = mode === 'usuarios' && draft?.username === usuario.username && Boolean(draft?.id);
  const protectedRole = mode === 'roles' && draft?.rol === 'ROLE_ADMIN';
  const visibleRows = rows.filter((r) =>
    `${r.username || ''} ${r.nombre || ''} ${ROLES[r.rol] || ''}`
      .toLowerCase()
      .includes(search.toLowerCase()),
  );
  return (
    <section
      aria-label={
        mode === 'general'
          ? 'Ajustes globales'
          : mode === 'usuarios'
            ? 'Usuarios'
            : 'Roles y permisos'
      }
    >
      <div className="st-heading">
        <div>
          <h3>
            {mode === 'general'
              ? 'Configuración global'
              : mode === 'usuarios'
                ? 'Usuarios'
                : 'Roles y permisos'}
          </h3>
          <p>
            {mode === 'roles'
              ? 'Permisos sobre las API operativas. La administración de configuración está reservada al administrador.'
              : mode === 'usuarios'
                ? 'Crea cuentas, modifica sus datos o suspende su acceso.'
                : 'Identidad, formatos regionales y disponibilidad del sistema.'}
          </p>
        </div>
        <div className="st-actions">
          <button className="st-btn" disabled={busy} onClick={reload}>
            Recargar
          </button>
          {mode === 'usuarios' && (
            <button
              className="st-btn"
              disabled={busy}
              onClick={() =>
                select({ username: '', nombre: '', rol: 'ROLE_DUENO', activo: true, password: '' })
              }
            >
              Crear usuario
            </button>
          )}
        </div>
      </div>
      {error && (
        <p role="alert" className="st-notice st-error">
          {error}
          {blocked && ' Recarga y revisa los datos antes de volver a guardar.'}
        </p>
      )}
      {message && (
        <p role="status" className="st-notice st-success">
          {message}
        </p>
      )}
      {busy && (
        <p role="status" className="st-help">
          Procesando…
        </p>
      )}
      {mode !== 'general' && (
        <div className="st-editor">
          <label className="st-field">
            Buscar
            <input type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
          </label>
          <div className="st-table-scroll">
            <table className="st-table">
              <thead>
                <tr>
                  {(mode === 'usuarios'
                    ? ['Usuario', 'Nombre', 'Rol', 'Estado', 'Acción']
                    : ['Rol', 'Leer', 'Editar', 'Eliminar', 'Acción']
                  ).map((h) => (
                    <th key={h}>{h}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {visibleRows.map((r) => (
                  <tr key={r.id || r.rol}>
                    {mode === 'usuarios' ? (
                      <>
                        <td>{r.username}</td>
                        <td>{r.nombre}</td>
                        <td>{ROLES[r.rol]}</td>
                        <td>{r.activo ? 'Activo' : 'Suspendido'}</td>
                      </>
                    ) : (
                      <>
                        <td>{ROLES[r.rol]}</td>
                        {['leer', 'editar', 'eliminar'].map((k) => (
                          <td key={k}>{r[k] ? 'Permitido' : 'Restringido'}</td>
                        ))}
                      </>
                    )}
                    <td>
                      <button
                        className="st-btn"
                        disabled={busy}
                        onClick={() => select(r)}
                        aria-label={`Editar ${r.username || ROLES[r.rol]}`}
                      >
                        Ver / editar
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {!busy && !visibleRows.length && (
            <p className="st-empty">No hay registros que coincidan.</p>
          )}
        </div>
      )}
      {draft && (
        <form className="st-editor st-admin-form" onSubmit={save}>
          <div className="st-heading">
            <h3>
              {mode === 'general'
                ? 'Ajustes generales'
                : mode === 'usuarios'
                  ? draft.id
                    ? `Editar ${draft.username}`
                    : 'Crear usuario'
                  : ROLES[draft.rol]}
            </h3>
            <span className="st-muted">{dirty ? 'Sin guardar' : 'Sin cambios'}</span>
          </div>
          <fieldset className="st-fields" disabled={busy || blocked || protectedRole}>
            {mode === 'general' ? (
              <>
                <label className="st-field">
                  Nombre de la aplicación
                  <input
                    required
                    maxLength={80}
                    value={draft.nombre}
                    onChange={(e) => change('nombre', e.target.value)}
                  />
                </label>
                <label className="st-field">
                  Logotipo (URL HTTPS)
                  <input
                    type="url"
                    maxLength={2048}
                    placeholder="https://…"
                    value={draft.logotipo}
                    onChange={(e) => change('logotipo', e.target.value)}
                  />
                  <small>Deja vacío para usar el símbolo de autobús.</small>
                </label>
                <label className="st-field">
                  Zona horaria
                  <input
                    required
                    list="settings-timezones"
                    value={draft.zonaHoraria}
                    onChange={(e) => change('zonaHoraria', e.target.value)}
                  />
                  <datalist id="settings-timezones">
                    {[
                      'America/El_Salvador',
                      'America/Guatemala',
                      'America/Mexico_City',
                      'America/New_York',
                      'Europe/Madrid',
                      'UTC',
                    ].map((z) => (
                      <option key={z} value={z} />
                    ))}
                  </datalist>
                  <small>
                    Identificador IANA; se aplica a las fechas y relojes de la aplicación.
                  </small>
                </label>
                <label className="st-field">
                  Idioma de fechas y números
                  <select value={draft.idioma} onChange={(e) => change('idioma', e.target.value)}>
                    <option value="es-SV">Español (El Salvador)</option>
                    <option value="en-US">Inglés (Estados Unidos)</option>
                  </select>
                  <small>Los textos de la interfaz se mantienen en español.</small>
                </label>
                <label className="st-check st-full">
                  <input
                    type="checkbox"
                    checked={draft.mantenimiento}
                    onChange={(e) => change('mantenimiento', e.target.checked)}
                  />
                  Modo mantenimiento
                </label>
                <p className="st-help st-full">
                  Restringe el acceso operativo de las cuentas no administradoras. Los
                  administradores pueden desactivarlo desde aquí. La recepción RFID continúa.
                </p>
              </>
            ) : mode === 'usuarios' ? (
              <>
                <label className="st-field">
                  Usuario
                  <input
                    required
                    readOnly={Boolean(draft.id)}
                    pattern="[a-zA-Z0-9._@\-]+"
                    maxLength={100}
                    value={draft.username}
                    onChange={(e) => change('username', e.target.value)}
                    autoComplete="off"
                  />
                </label>
                <label className="st-field">
                  Nombre
                  <input
                    required
                    maxLength={120}
                    value={draft.nombre}
                    onChange={(e) => change('nombre', e.target.value)}
                  />
                </label>
                <label className="st-field">
                  Rol
                  <select
                    disabled={self}
                    value={draft.rol}
                    onChange={(e) => change('rol', e.target.value)}
                  >
                    {Object.entries(ROLES).map(([value, label]) => (
                      <option key={value} value={value}>
                        {label}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="st-field">
                  {draft.id ? 'Nueva contraseña (opcional)' : 'Contraseña'}
                  <input
                    type="password"
                    autoComplete="new-password"
                    minLength={12}
                    maxLength={72}
                    required={!draft.id}
                    value={draft.password}
                    onChange={(e) => change('password', e.target.value)}
                  />
                  <small>
                    Mínimo 12 caracteres; máximo 72 bytes UTF-8. Cambiarla cierra las sesiones de
                    esta cuenta.
                  </small>
                </label>
                <label className="st-check st-full">
                  <input
                    type="checkbox"
                    disabled={self}
                    checked={draft.activo}
                    onChange={(e) => change('activo', e.target.checked)}
                  />
                  Cuenta activa
                </label>
                <p className="st-help st-full">
                  Suspender conserva el historial y revoca las sesiones. No puedes suspender tu
                  propia cuenta ni cambiar tu propio rol.
                </p>
              </>
            ) : (
              <>
                {['leer', 'editar', 'eliminar'].map((k) => (
                  <label className="st-check" key={k}>
                    <input
                      type="checkbox"
                      checked={draft[k]}
                      onChange={(e) => change(k, e.target.checked)}
                    />
                    {k === 'leer' ? 'Leer' : k === 'editar' ? 'Crear y editar' : 'Eliminar'}
                  </label>
                ))}
                <p className="st-help st-full">
                  Se aplican inmediatamente a las solicitudes del rol. Editar y eliminar requieren
                  lectura.
                </p>
              </>
            )}
          </fieldset>
          {protectedRole ? (
            <p className="st-notice">
              Los permisos del administrador están protegidos para conservar el acceso a la gestión
              del sistema.
            </p>
          ) : (
            <div className="st-actions">
              <button className="st-btn st-primary" disabled={busy || blocked || !dirty}>
                Guardar cambios
              </button>
              <button
                type="button"
                className="st-btn"
                disabled={busy}
                onClick={() => {
                  if (canDiscard()) {
                    setDraft(mode === 'general' ? base : null);
                    setBase(mode === 'general' ? base : null);
                  }
                }}
              >
                Cancelar
              </button>
            </div>
          )}
        </form>
      )}
    </section>
  );
}
