import { useCallback, useEffect, useState } from 'react';
import { Settings, Users, Database, ShieldCheck } from 'lucide-react';
import { AdminSettingsForms } from './AdminSettingsForms.jsx';
import { CatalogSettings } from './CatalogSettings.jsx';
import { apiJSON } from '../../api/http.js';

const SECCIONES = [
  {
    id: 'general',
    label: 'Configuración general',
    icon: Settings,
    description: 'Identidad, idioma y disponibilidad del sistema.',
  },
  {
    id: 'accesos',
    label: 'Control de accesos',
    icon: Users,
    description: 'Usuarios, roles y permisos de acceso.',
  },
  {
    id: 'datos',
    label: 'Gestión de datos',
    icon: Database,
    description: 'Catálogos y parámetros de la terminal.',
  },
  {
    id: 'seguridad',
    label: 'Seguridad y logs',
    icon: ShieldCheck,
    description: 'Consulta quién modificó los registros.',
  },
];

function Seguridad() {
  const [revision, setRevision] = useState(0);
  const [estado, setEstado] = useState({ loading: true, rows: [], error: '' });
  useEffect(() => {
    let vigente = true;
    apiJSON('/api/settings/auditoria')
      .then((rows) => {
        if (!Array.isArray(rows)) throw new Error('No se pudo interpretar el historial.');
        if (vigente) setEstado({ loading: false, rows, error: '' });
      })
      .catch((e) => {
        if (vigente) setEstado({ loading: false, rows: [], error: e.message });
      });
    return () => {
      vigente = false;
    };
  }, [revision]);
  function actualizar() {
    setEstado({ loading: true, rows: [], error: '' });
    setRevision((r) => r + 1);
  }
  function contenido(value) {
    if (!value) return 'Sin registro';
    try {
      return JSON.stringify(JSON.parse(value), null, 2);
    } catch {
      return String(value);
    }
  }
  return (
    <section className="st-editor" aria-labelledby="audit-title">
      <div className="st-heading">
        <div>
          <h3 id="audit-title">Historial de auditoría</h3>
          <p>Últimos 100 cambios, del más reciente al más antiguo.</p>
        </div>
        <button className="st-btn" disabled={estado.loading} onClick={actualizar}>
          Actualizar
        </button>
      </div>
      {estado.loading ? (
        <p role="status" className="st-empty">
          Consultando historial…
        </p>
      ) : estado.error ? (
        <p role="alert" className="st-notice st-error">
          {estado.error}
        </p>
      ) : (
        <div className="st-history">
          {estado.rows.map((r) => (
            <details key={r.id}>
              <summary>
                <strong>{r.entidad}</strong> · {r.actor}
                <span>{r.instante}</span>
              </summary>
              <div className="st-history-grid">
                {['antes', 'despues'].map((k) => (
                  <div key={k}>
                    <h4>{k === 'antes' ? 'Antes' : 'Después'}</h4>
                    <pre>{contenido(r[k])}</pre>
                  </div>
                ))}
              </div>
            </details>
          ))}
          {!estado.rows.length && <p className="st-empty">Todavía no hay cambios registrados.</p>}
        </div>
      )}
    </section>
  );
}

export function VistaSettings({ usuario, onEditorState }) {
  const [seccion, setSeccion] = useState('general');
  const [acceso, setAcceso] = useState('usuarios');
  const [editor, setEditor] = useState({ dirty: false, busy: false });
  const editorState = useCallback(
    (value) => {
      setEditor(value);
      onEditorState?.(value);
    },
    [onEditorState],
  );
  function navegar(id) {
    if (id === seccion || editor.busy) return;
    if (editor.dirty && !window.confirm('Hay cambios sin guardar. ¿Descartarlos?')) return;
    setSeccion(id);
  }
  if (usuario?.rol !== 'ROLE_ADMIN')
    return (
      <section className="st-settings">
        <h2>Acceso restringido</h2>
        <p>Necesitas una cuenta administradora para acceder a Configuración.</p>
      </section>
    );
  const activa = SECCIONES.find((s) => s.id === seccion);
  return (
    <section className="st-settings" aria-labelledby="settings-title">
      <header className="st-heading">
        <div>
          <p className="st-eyebrow">Administración</p>
          <h2 id="settings-title">Configuración</h2>
          <p>Gestiona la aplicación, sus accesos y la información de la terminal.</p>
        </div>
      </header>
      <nav className="st-section-nav" aria-label="Secciones de configuración">
        {SECCIONES.map(({ id, label, icon: Icono, description }) => (
          <button
            key={id}
            type="button"
            disabled={editor.busy}
            aria-current={seccion === id ? 'page' : undefined}
            aria-controls="settings-content"
            onClick={() => navegar(id)}
          >
            <Icono size={22} aria-hidden="true" />
            <span>
              <strong>{label}</strong>
              <small>{description}</small>
            </span>
          </button>
        ))}
      </nav>
      <div id="settings-content" aria-label={activa.label}>
        {seccion === 'general' && (
          <AdminSettingsForms
            key="general"
            mode="general"
            usuario={usuario}
            onEditorState={editorState}
          />
        )}
        {seccion === 'accesos' && (
          <>
            <nav className="st-tabs" aria-label="Opciones de acceso">
              {[
                ['usuarios', 'Usuarios'],
                ['roles', 'Roles y permisos'],
              ].map(([id, label]) => (
                <button
                  key={id}
                  disabled={editor.busy}
                  aria-current={acceso === id ? 'page' : undefined}
                  onClick={() => {
                    if (
                      id === acceso ||
                      (editor.dirty && !window.confirm('Hay cambios sin guardar. ¿Descartarlos?'))
                    )
                      return;
                    setAcceso(id);
                  }}
                >
                  {label}
                </button>
              ))}
            </nav>
            <AdminSettingsForms
              key={acceso}
              mode={acceso}
              usuario={usuario}
              onEditorState={editorState}
            />
          </>
        )}
        {seccion === 'datos' && <CatalogSettings usuario={usuario} onEditorState={editorState} />}
        {seccion === 'seguridad' && <Seguridad />}
      </div>
    </section>
  );
}
