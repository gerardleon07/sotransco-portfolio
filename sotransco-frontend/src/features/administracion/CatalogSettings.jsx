import { programarConsulta } from '../../utils/consultaInicial.js';
import { useCallback, useEffect, useRef, useState } from 'react';
import { apiJSON } from '../../api/http.js';
import { asignarConductor, guardarCatalogo, guardarParametros } from './backendService.js';

const TIPOS = {
  autobuses: 'Autobuses',
  lectores: 'Lectores',
  andenes: 'Andenes',
  conductores: 'Conductores',
  parametros: 'Parámetros',
};
const GRUPOS = {
  D: ['RUTA_53D'],
  TANDEM: ['RUTA_53E', 'RUTA_53G'],
  A: ['RUTA_53A'],
  J: ['RUTA_53J'],
  IDA: ['RUTA_53C', 'RUTA_53K'],
  REGRESO: ['RUTA_53C', 'RUTA_53K'],
};
const copiar = (valor) => JSON.parse(JSON.stringify(valor));
const ruta = (valor) => String(valor).replace('RUTA_53', '53-');
function nuevo(tipo) {
  if (tipo === 'autobuses')
    return {
      codigo: '',
      nombre: '',
      placa: '',
      uidTag: '',
      ramal: 'RUTA_53D',
      capacidad: 40,
      activo: true,
    };
  if (tipo === 'lectores') return { numero: '', nombre: '', activo: true };
  if (tipo === 'conductores')
    return { nombre: '', documento: '', telefono: '', autobusId: '', activo: true };
  return {
    codigo: '',
    nombre: '',
    lectorId: '',
    grupo: 'D',
    capacidad: 1,
    ramales: ['RUTA_53D'],
    activo: true,
  };
}
function cuerpo(tipo, d) {
  const version = d.version === undefined ? {} : { version: d.version };
  if (tipo === 'parametros')
    return {
      ...version,
      umbralDescansoCortoMinutos: Number(d.umbralDescansoCortoMinutos),
      salidaTrasLlegadaMinutos: Number(d.salidaTrasLlegadaMinutos),
    };
  if (tipo === 'lectores')
    return { ...version, nombre: d.nombre.trim(), numero: Number(d.numero), activo: d.activo };
  if (tipo === 'conductores')
    return {
      nombre: d.nombre.trim(),
      documento: d.documento.trim(),
      telefono: d.telefono.trim(),
      activo: d.activo,
      version: d.version,
    };
  const base = {
    ...version,
    codigo: d.codigo.trim(),
    nombre: d.nombre.trim(),
    capacidad: Number(d.capacidad),
    activo: d.activo,
  };
  if (tipo === 'autobuses')
    return { ...base, placa: d.placa.trim(), uidTag: d.uidTag.trim(), ramal: d.ramal };
  return { ...base, lectorId: d.lectorId, grupo: d.grupo, ramales: d.ramales };
}
function validar(tipo, d, datos) {
  const entero = (v, min, max) =>
    String(v).trim() !== '' && Number.isInteger(Number(v)) && Number(v) >= min && Number(v) <= max;
  if (tipo === 'parametros') {
    if (
      String(d.umbralDescansoCortoMinutos).trim() === '' ||
      !Number.isFinite(Number(d.umbralDescansoCortoMinutos)) ||
      Number(d.umbralDescansoCortoMinutos) < 0
    )
      return 'El umbral debe ser un número mayor o igual a cero.';
    if (
      String(d.salidaTrasLlegadaMinutos).trim() === '' ||
      !Number.isFinite(Number(d.salidaTrasLlegadaMinutos)) ||
      Number(d.salidaTrasLlegadaMinutos) <= 0
    )
      return 'El desfase de salida debe ser mayor que cero.';
    return '';
  }
  if (!d.nombre.trim()) return 'Escribe el nombre visible.';
  if (tipo === 'lectores')
    return entero(d.numero, 1, 65535)
      ? ''
      : 'El número de lector debe ser un entero entre 1 y 65535.';
  if (tipo === 'conductores') return '';
  if (!d.codigo.trim()) return 'Escribe el código.';
  if (!entero(d.capacidad, 1, tipo === 'autobuses' ? 300 : 100))
    return 'Revisa la capacidad: debe ser un entero dentro del rango indicado.';
  if (tipo === 'autobuses')
    return d.placa.trim() && d.uidTag.trim() ? '' : 'Placa y UID RFID son obligatorios.';
  if (/^(BAHIA_|FILA_)/i.test(d.codigo.trim()) || /^FUERA$/i.test(d.codigo.trim()))
    return 'Ese código está reservado para ubicaciones del motor.';
  if (!d.ramales.length || d.ramales.some((r) => !GRUPOS[d.grupo]?.includes(r)))
    return 'Selecciona al menos una ruta compatible con el grupo.';
  const lector = datos.lectores.find((l) => l.idInterno === d.lectorId);
  if (!lector || (d.activo && !lector.activo)) return 'Un andén activo necesita un lector activo.';
  if (datos.andenes.some((a) => a.idInterno !== d.idInterno && a.lectorId === d.lectorId))
    return 'Ese lector ya está vinculado a otro andén, incluso si está inactivo.';
  return '';
}
function Texto({ label, name, draft, cambiar, maxLength = 120, ...props }) {
  return (
    <label className="st-field">
      {label}
      <input
        name={name}
        value={draft[name] ?? ''}
        onChange={(e) => cambiar(name, e.target.value)}
        maxLength={maxLength}
        required
        {...props}
      />
    </label>
  );
}
function Auditoria({ registros }) {
  return (
    <div className="st-history">
      {registros.map((r) => (
        <details key={r.id}>
          <summary>
            <strong>{r.entidad}</strong> · {r.actor} <span>{r.instante}</span>
          </summary>
          <div className="st-history-grid">
            {['antes', 'despues'].map((k) => (
              <div key={k}>
                <h3>{k === 'antes' ? 'Antes' : 'Después'}</h3>
                <pre>{formatear(r[k])}</pre>
              </div>
            ))}
          </div>
        </details>
      ))}
      {!registros.length && <p className="st-empty">Todavía no hay cambios registrados.</p>}
    </div>
  );
}
function formatear(valor) {
  if (!valor) return 'Sin registro anterior';
  try {
    return JSON.stringify(JSON.parse(valor), null, 2);
  } catch {
    return String(valor);
  }
}

export function CatalogSettings({ usuario, onEditorState, initialType = 'autobuses' }) {
  const [datos, setDatos] = useState(null);
  const [motor, setMotor] = useState(null);
  const [tipo, setTipo] = useState(initialType);
  const [draft, setDraft] = useState(null);
  const [base, setBase] = useState(null);
  const [busqueda, setBusqueda] = useState('');
  const [filtro, setFiltro] = useState('todos');
  const [busy, setBusy] = useState(false);
  const [bloqueado, setBloqueado] = useState(false);
  const [mensaje, setMensaje] = useState(null);
  const [historial, setHistorial] = useState([]);
  const [errorHistorial, setErrorHistorial] = useState('');
  const vivo = useRef(false);
  const lock = useRef(false);
  const generacion = useRef(0);
  const dirty = Boolean(draft && JSON.stringify(draft) !== JSON.stringify(base));
  const admin = usuario?.rol === 'ROLE_ADMIN';
  useEffect(() => {
    onEditorState?.({ dirty, busy });
  }, [dirty, busy, onEditorState]);
  useEffect(() => () => onEditorState?.({ dirty: false, busy: false }), [onEditorState]);
  useEffect(() => {
    const avisar = (e) => {
      if (dirty || busy) {
        e.preventDefault();
        e.returnValue = '';
      }
    };
    window.addEventListener('beforeunload', avisar);
    return () => window.removeEventListener('beforeunload', avisar);
  }, [dirty, busy]);

  const leer = useCallback(async () => {
    const [d, m] = await Promise.all([apiJSON('/api/settings'), apiJSON('/api/simulacion/estado')]);
    if (
      !Array.isArray(d?.autobuses) ||
      !Array.isArray(d?.lectores) ||
      !Array.isArray(d?.andenes) ||
      !Array.isArray(d?.ramales) ||
      !d?.parametros ||
      !m?.estadoMotor
    )
      throw new Error('El backend devolvió una configuración incompleta.');
    return { d, m };
  }, []);
  useEffect(() => {
    vivo.current = true;
    const turno = ++generacion.current;
    const cancelarInicio = programarConsulta(() => {
      if (!admin) return;
      lock.current = true;
      setBusy(true);
      leer()
        .then(({ d, m }) => {
          if (vivo.current && generacion.current === turno) {
            setDatos(d);
            setMotor(m);
            if (initialType === 'parametros') {
              setDraft(copiar(d.parametros));
              setBase(copiar(d.parametros));
            }
          }
        })
        .catch((e) => {
          if (vivo.current && generacion.current === turno)
            setMensaje({ error: true, texto: e.message });
        })
        .finally(() => {
          if (vivo.current && generacion.current === turno) {
            lock.current = false;
            setBusy(false);
          }
        });
    });
    return () => {
      vivo.current = false;
      cancelarInicio();
    };
  }, [admin, leer, initialType]);
  // Solo se actualiza el estado del motor; nunca se pisa un formulario abierto.
  useEffect(() => {
    if (!admin) return;
    let activo = true;
    let timer;
    async function consultar() {
      if (!lock.current) {
        try {
          const m = await apiJSON('/api/simulacion/estado');
          if (activo) setMotor(m);
        } catch {
          if (activo) setMotor(null);
        }
      }
      if (activo) timer = setTimeout(consultar, 5000);
    }
    timer = setTimeout(consultar, 5000);
    return () => {
      activo = false;
      clearTimeout(timer);
    };
  }, [admin]);
  function descartar() {
    return !dirty || window.confirm('Hay cambios sin guardar. ¿Descartarlos?');
  }
  function abrir(registro) {
    if (lock.current || !descartar()) return;
    setDraft(copiar(registro));
    setBase(copiar(registro));
    setMensaje(null);
  }
  async function verHistorial() {
    setErrorHistorial('');
    try {
      const lista = await apiJSON('/api/settings/auditoria');
      if (!Array.isArray(lista)) throw new Error('Historial inválido.');
      if (vivo.current) setHistorial(lista);
    } catch (e) {
      if (vivo.current) setErrorHistorial(e.message);
    }
  }
  function seccion(t) {
    if (lock.current || !descartar()) return;
    setTipo(t);
    setBusqueda('');
    setDraft(t === 'parametros' ? copiar(datos.parametros) : null);
    setBase(t === 'parametros' ? copiar(datos.parametros) : null);
    setMensaje(null);
    if (t === 'auditoria') verHistorial();
  }
  async function recargar() {
    if (lock.current || !descartar()) return;
    lock.current = true;
    setBusy(true);
    setMensaje(null);
    try {
      const { d, m } = await leer();
      if (!vivo.current) return;
      setDatos(d);
      setMotor(m);
      setBloqueado(false);
      setDraft(null);
      setBase(null);
      if (tipo === 'parametros') {
        setDraft(copiar(d.parametros));
        setBase(copiar(d.parametros));
      }
      if (tipo === 'auditoria') await verHistorial();
    } catch (e) {
      if (vivo.current) {
        setBloqueado(true);
        setMensaje({ error: true, texto: e.message });
      }
    } finally {
      if (vivo.current) {
        lock.current = false;
        setBusy(false);
      }
    }
  }
  async function guardar(e) {
    e.preventDefault();
    if (lock.current || !draft || bloqueado) return;
    const error = validar(tipo, draft, datos);
    if (error) {
      setMensaje({ error: true, texto: error });
      return;
    }
    if (
      base?.activo &&
      !draft.activo &&
      !window.confirm('¿Desactivar este registro? Se conservará su historial.')
    )
      return;
    lock.current = true;
    setBusy(true);
    setMensaje(null);
    let enviado = false;
    try {
      const m = await apiJSON('/api/simulacion/estado');
      if (!vivo.current) return;
      setMotor(m);
      if (m.estadoMotor !== 'DETENIDO')
        throw new Error(
          'Crea una nueva sesión en el simulador y déjala sin iniciar. Pausar no basta.',
        );
      enviado = true;
      const resultado =
        tipo === 'parametros'
          ? await guardarParametros(cuerpo(tipo, draft))
          : await guardarCatalogo(tipo, draft.idInterno, cuerpo(tipo, draft));
      if (tipo === 'conductores' && draft.autobusId)
        await asignarConductor(resultado.idInterno, draft.autobusId);
      if (!vivo.current) return;
      setDraft(copiar(resultado));
      setBase(copiar(resultado));
      // La escritura puede cambiar versiones y relaciones de otros catálogos.
      const { d, m: actual } = await leer();
      if (!vivo.current) return;
      setDatos(d);
      setMotor(actual);
      setBloqueado(false);
      const guardado =
        tipo === 'parametros'
          ? d.parametros
          : d[tipo].find((r) => r.idInterno === resultado.idInterno);
      if (guardado) {
        setDraft(copiar(guardado));
        setBase(copiar(guardado));
      }
      setMensaje({
        error: false,
        texto: 'Cambios guardados. El historial registra quién realizó la modificación.',
      });
    } catch (error) {
      if (vivo.current) {
        const revisar = enviado && (!error.status || error.status >= 500 || error.status === 409);
        if (revisar) setBloqueado(true);
        setMensaje({
          error: true,
          texto: `${error.message}${revisar ? ' Recarga los datos y revisa el registro antes de guardar otra vez. No se reintentó la escritura.' : ''}`,
        });
      }
    } finally {
      if (vivo.current) {
        lock.current = false;
        setBusy(false);
      }
    }
  }
  function cambiar(nombre, valor) {
    setDraft((d) => ({ ...d, [nombre]: valor }));
  }
  if (!admin)
    return (
      <section className="st-settings">
        <h2>Acceso restringido</h2>
        <p>Settings requiere una cuenta administradora.</p>
      </section>
    );
  const permiso = Boolean(motor?.estadoMotor === 'DETENIDO' && !busy && !bloqueado);
  const lista = datos?.[tipo] || [];
  const registros = Array.isArray(lista)
    ? lista.filter(
        (r) =>
          (filtro === 'todos' || (filtro === 'activos') === r.activo) &&
          [r.codigo, r.nombre, r.numero, r.placa, r.uidTag, r.documento].some((v) =>
            String(v ?? '')
              .toLowerCase()
              .includes(busqueda.toLowerCase()),
          ),
      )
    : [];
  const lectoresOcupados = new Set(
    (datos?.andenes || []).filter((a) => a.idInterno !== draft?.idInterno).map((a) => a.lectorId),
  );
  return (
    <section className="st-settings" aria-labelledby="st-title">
      <header className="st-heading">
        <div>
          <p className="st-eyebrow">Administración</p>
          <h2 id="st-title">Gestión de datos</h2>
          <p>Autobuses, lectores, andenes, conductores y parámetros operativos.</p>
        </div>
        <button type="button" className="st-btn" disabled={busy} onClick={recargar}>
          {busy ? 'Procesando…' : 'Recargar datos'}
        </button>
      </header>
      <p className="st-notice">
        {motor?.estadoMotor === 'DETENIDO'
          ? 'Simulador detenido: puedes guardar cambios.'
          : motor
            ? `Simulador ${motor.estadoMotor.toLowerCase()}. Para guardar, crea Nueva sesión y déjala sin iniciar.`
            : 'Consultando disponibilidad del simulador.'}{' '}
        Los cambios de catálogo también requieren cerrar los recorridos observados activos,
        incluidos los de pruebas. El servidor comprueba esta condición al guardar.
      </p>
      {mensaje && (
        <p
          role={mensaje.error ? 'alert' : 'status'}
          className={`st-notice ${mensaje.error ? 'st-error' : 'st-success'}`}
        >
          {mensaje.texto}
        </p>
      )}
      {!datos ? (
        <p className="st-empty">
          {busy ? 'Cargando configuración…' : 'No hay datos disponibles. Pulsa Recargar datos.'}
        </p>
      ) : (
        <>
          <nav className="st-tabs" aria-label="Secciones de Settings">
            {Object.entries(TIPOS).map(([id, label]) => (
              <button
                type="button"
                key={id}
                aria-current={tipo === id ? 'page' : undefined}
                disabled={busy}
                onClick={() => seccion(id)}
              >
                {label}
              </button>
            ))}
          </nav>
          {tipo === 'auditoria' ? (
            <>
              <div className="st-heading">
                <p>Últimos 100 cambios · más reciente primero</p>
                <button className="st-btn" onClick={verHistorial}>
                  Actualizar historial
                </button>
              </div>
              {errorHistorial && (
                <p role="alert" className="st-notice st-error">
                  {errorHistorial}
                </p>
              )}
              <Auditoria registros={historial} />
            </>
          ) : (
            <div className="st-catalog-layout">
              {tipo !== 'parametros' && (
                <section className="st-list">
                  <div className="st-heading">
                    <h3>{TIPOS[tipo]}</h3>
                    <button
                      type="button"
                      className="st-btn"
                      disabled={busy}
                      onClick={() => abrir(nuevo(tipo))}
                    >
                      Crear
                    </button>
                  </div>
                  <label className="st-field">
                    Buscar
                    <input
                      type="search"
                      value={busqueda}
                      onChange={(e) => setBusqueda(e.target.value)}
                      placeholder="Código, nombre o identificador"
                    />
                  </label>
                  <label className="st-field">
                    Mostrar
                    <select value={filtro} onChange={(e) => setFiltro(e.target.value)}>
                      <option value="todos">Todos</option>
                      <option value="activos">Activos</option>
                      <option value="inactivos">Inactivos</option>
                    </select>
                  </label>
                  <div className="st-table-scroll">
                    <table className="st-table">
                      <thead>
                        <tr>
                          <th>Identificador</th>
                          <th>Nombre</th>
                          <th>Estado</th>
                          <th>Acción</th>
                        </tr>
                      </thead>
                      <tbody>
                        {registros.map((r) => (
                          <tr key={r.idInterno}>
                            <td>
                              {r.codigo || r.documento || (r.numero ? `Lector ${r.numero}` : '—')}
                            </td>
                            <td>{r.nombre}</td>
                            <td>{r.activo ? 'Activo' : 'Inactivo'}</td>
                            <td>
                              <button
                                type="button"
                                disabled={busy}
                                className="st-btn"
                                onClick={() => abrir(r)}
                              >
                                Ver / editar
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                    {!registros.length && <p className="st-empty">No hay coincidencias.</p>}
                  </div>
                </section>
              )}
              {draft ? (
                <form className="st-editor" onSubmit={guardar}>
                  <div className="st-heading">
                    <div>
                      <p className="st-eyebrow">
                        {tipo === 'parametros'
                          ? 'Tiempos de operación'
                          : draft.idInterno
                            ? 'Editar registro'
                            : 'Crear registro'}
                      </p>
                      <h3>
                        {tipo === 'parametros'
                          ? 'Parámetros de la sesión'
                          : draft.nombre || 'Nuevo registro'}
                      </h3>
                    </div>
                    <span className="st-muted">{dirty ? 'Sin guardar' : 'Sin cambios'}</span>
                  </div>
                  <fieldset disabled={busy} className="st-fields">
                    {tipo === 'parametros' ? (
                      <>
                        <Texto
                          label="Umbral de descanso corto (min)"
                          name="umbralDescansoCortoMinutos"
                          draft={draft}
                          cambiar={cambiar}
                          type="number"
                          min="0"
                          step="any"
                        />
                        <Texto
                          label="Salida después de la llegada (min)"
                          name="salidaTrasLlegadaMinutos"
                          draft={draft}
                          cambiar={cambiar}
                          type="number"
                          min="0.000001"
                          step="any"
                        />
                        <p className="st-help st-full">
                          El umbral permite al motor decidir el abordaje directo después del
                          desembarque. El segundo valor fija una salida de prueba relativa a la
                          llegada cuando no se indica una salida explícita. No se reinicia la sesión
                          desde esta pantalla.
                        </p>
                      </>
                    ) : (
                      <>
                        {tipo === 'conductores' ? null : tipo === 'lectores' ? (
                          <Texto
                            label="Número de lector"
                            name="numero"
                            draft={draft}
                            cambiar={cambiar}
                            type="number"
                            min="1"
                            max="65535"
                            step="1"
                          />
                        ) : (
                          <Texto
                            label="Código"
                            name="codigo"
                            draft={draft}
                            cambiar={cambiar}
                            maxLength={60}
                          />
                        )}
                        <Texto
                          label="Nombre visible"
                          name="nombre"
                          draft={draft}
                          cambiar={cambiar}
                        />
                        {tipo === 'autobuses' && (
                          <>
                            <Texto
                              label="Placa"
                              name="placa"
                              draft={draft}
                              cambiar={cambiar}
                              maxLength={40}
                            />
                            <Texto
                              label="UID RFID"
                              name="uidTag"
                              draft={draft}
                              cambiar={cambiar}
                              maxLength={128}
                            />
                            <label className="st-field">
                              Ruta
                              <select
                                value={draft.ramal}
                                required
                                onChange={(e) => cambiar('ramal', e.target.value)}
                              >
                                {datos.ramales.map((r) => (
                                  <option key={r.id} value={r.id}>
                                    {r.nombre}
                                  </option>
                                ))}
                              </select>
                            </label>
                          </>
                        )}
                        {tipo === 'conductores' && (
                          <>
                            <Texto
                              label="Documento"
                              name="documento"
                              draft={draft}
                              cambiar={cambiar}
                              maxLength={40}
                            />
                            <Texto
                              label="Teléfono"
                              name="telefono"
                              draft={draft}
                              cambiar={cambiar}
                              maxLength={40}
                            />
                            <label className="st-field st-full">
                              Unidad asociada
                              <select
                                value={draft.autobusId || ''}
                                onChange={(e) => cambiar('autobusId', e.target.value)}
                              >
                                <option value="">Sin unidad asociada</option>
                                {datos.autobuses
                                  .filter((a) => a.activo)
                                  .map((a) => (
                                    <option key={a.idInterno} value={a.idInterno}>
                                      {a.codigo} · {a.placa} · {a.ramal}
                                    </option>
                                  ))}
                              </select>
                            </label>
                            <p className="st-help st-full">
                              El conductor es un registro operativo independiente; esta asociación
                              no crea una cuenta de acceso.
                            </p>
                          </>
                        )}
                        {(tipo === 'autobuses' || tipo === 'andenes') && (
                          <Texto
                            label={
                              tipo === 'autobuses'
                                ? 'Capacidad de pasajeros (1–300)'
                                : 'Capacidad de unidades (1–100)'
                            }
                            name="capacidad"
                            draft={draft}
                            cambiar={cambiar}
                            type="number"
                            min="1"
                            max={tipo === 'autobuses' ? 300 : 100}
                            step="1"
                          />
                        )}
                        {tipo === 'andenes' && (
                          <>
                            <label className="st-field">
                              Lector asignado
                              <select
                                required
                                value={draft.lectorId}
                                onChange={(e) => cambiar('lectorId', e.target.value)}
                              >
                                <option value="">Selecciona un lector</option>
                                {datos.lectores.map((l) => (
                                  <option
                                    key={l.idInterno}
                                    value={l.idInterno}
                                    disabled={
                                      lectoresOcupados.has(l.idInterno) ||
                                      (draft.activo && !l.activo)
                                    }
                                  >
                                    Lector {l.numero} · {l.nombre}
                                    {!l.activo ? ' · Inactivo' : ''}
                                    {lectoresOcupados.has(l.idInterno) ? ' · Asignado' : ''}
                                  </option>
                                ))}
                              </select>
                            </label>
                            <label className="st-field">
                              Grupo de circulación
                              <select
                                value={draft.grupo}
                                onChange={(e) =>
                                  setDraft((d) => ({
                                    ...d,
                                    grupo: e.target.value,
                                    ramales: [...GRUPOS[e.target.value]],
                                  }))
                                }
                              >
                                {Object.keys(GRUPOS).map((g) => (
                                  <option key={g}>{g}</option>
                                ))}
                              </select>
                            </label>
                            <fieldset className="st-routes st-full">
                              <legend>Rutas permitidas</legend>
                              {(GRUPOS[draft.grupo] || []).map((r) => (
                                <label key={r}>
                                  <input
                                    type="checkbox"
                                    checked={draft.ramales.includes(r)}
                                    onChange={(e) =>
                                      cambiar(
                                        'ramales',
                                        e.target.checked
                                          ? [...draft.ramales, r]
                                          : draft.ramales.filter((v) => v !== r),
                                      )
                                    }
                                  />
                                  {ruta(r)}
                                </label>
                              ))}
                            </fieldset>
                          </>
                        )}
                        <label className="st-check st-full">
                          <input
                            type="checkbox"
                            checked={draft.activo}
                            onChange={(e) => cambiar('activo', e.target.checked)}
                          />{' '}
                          Registro activo
                        </label>
                        <p className="st-help st-full">
                          Desactivar conserva el registro y su historial. Los códigos, placas, UID y
                          números ya usados siguen reservados según el catálogo.
                        </p>
                        {tipo === 'lectores' && (
                          <p className="st-help st-full">
                            Al desactivar un lector, su andén vinculado deja de estar disponible en
                            el catálogo operativo. Cambiar el número también actualiza la referencia
                            del andén.
                          </p>
                        )}
                      </>
                    )}
                  </fieldset>
                  <div className="st-actions">
                    <button
                      className="st-btn st-primary"
                      type="submit"
                      disabled={!permiso || !dirty}
                    >
                      {busy ? 'Guardando…' : 'Guardar cambios'}
                    </button>
                    <button
                      className="st-btn"
                      type="button"
                      disabled={busy || !dirty}
                      onClick={() => {
                        if (descartar()) setDraft(copiar(base));
                      }}
                    >
                      Descartar cambios
                    </button>
                  </div>
                  {!permiso && (
                    <p className="st-help">
                      {bloqueado
                        ? 'Recarga y revisa los datos antes de volver a guardar.'
                        : 'El guardado requiere una sesión detenida y conexión disponible.'}
                    </p>
                  )}
                  {draft.idInterno && (
                    <details className="st-technical">
                      <summary>Identificación del registro</summary>
                      <p>ID interno: {draft.idInterno}</p>
                      <p>Versión: {draft.version}</p>
                    </details>
                  )}
                </form>
              ) : (
                <div className="st-editor st-empty">
                  <h3>Selecciona un registro</h3>
                  <p>Consulta sus datos, actualízalos o crea uno nuevo desde la lista.</p>
                </div>
              )}
            </div>
          )}
        </>
      )}
    </section>
  );
}
