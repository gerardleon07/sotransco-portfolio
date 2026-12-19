import { getAppConfig } from '../../hooks/useAppConfig.js';
import { useEffect, useRef, useState } from 'react';
import { apiFetch } from '../../api/http.js';
import { ComparadorUmbrales } from './ComparadorUmbrales.jsx';
import { ESTADOS, EVENTOS, GRUPOS, ubicacionLegible } from '../../utils/operacionVista.js';
const fmt = (v) =>
  Number.isFinite(v)
    ? v.toLocaleString(getAppConfig().idioma, { maximumFractionDigits: 3 })
    : 'Sin muestra';
const ruta = (v) => String(v || '').replace('RUTA_53', '53-');
const nuevoViaje = () => ({
  id: '',
  ramal: '',
  entrada: '',
  llegada: 0,
  salidaProgramada: 15,
  desembarque: 2,
  abordaje: 4,
  intercambio: 4,
});
const esIntercambio = (ramal) => ['RUTA_53C', 'RUTA_53K'].includes(ramal);
const servicio = (v) =>
  esIntercambio(v.ramal)
    ? `${fmt(v.intercambio)} min de intercambio`
    : v.ramal === 'RUTA_53G'
      ? `${fmt(v.abordaje)} min de abordaje`
      : `${fmt(v.desembarque)} min desembarque + ${fmt(v.abordaje)} min abordaje`;
function relato(paso, indice) {
  if (indice === 0)
    return 'El escenario está preparado. Pulsa Siguiente para ver la primera llegada.';
  if (!paso.eventos.length)
    return 'Se alcanzó el cierre del escenario; revisa las unidades que siguen dentro.';
  const ultimos = new Map();
  paso.eventos.forEach((h) => ultimos.set(h.idBus, h));
  const lista = [...ultimos.values()];
  return (
    lista
      .slice(0, 2)
      .map(
        (h) => `${h.idBus}: ${EVENTOS[h.evento] || h.evento} en ${ubicacionLegible(h.ubicacion)}`,
      )
      .join('. ') +
    (lista.length > 2
      ? `. También hay cambios en ${lista.length - 2} unidades más; puedes consultar los eventos del paso.`
      : '.')
  );
}
const estado = (v) =>
  ESTADOS[v] ||
  String(v || '')
    .replaceAll('_', ' ')
    .toLowerCase();
function descargar(nombre, datos) {
  const u = URL.createObjectURL(
    new Blob([JSON.stringify(datos, null, 2)], { type: 'application/json' }),
  );
  const a = document.createElement('a');
  a.href = u;
  a.download = nombre;
  a.click();
  setTimeout(() => URL.revokeObjectURL(u), 1000);
}
function revisar(c) {
  if (
    !c ||
    typeof c.nombre !== 'string' ||
    typeof c.procedencia !== 'string' ||
    !Number.isFinite(c.horizonte) ||
    !Number.isFinite(c.umbral) ||
    !Array.isArray(c.puntos) ||
    !Array.isArray(c.viajes) ||
    c.puntos.length > 40 ||
    c.viajes.length > 2000
  )
    throw new Error('El archivo no contiene un escenario compatible.');
  for (const p of c.puntos)
    if (
      !p ||
      typeof p.codigo !== 'string' ||
      typeof p.grupo !== 'string' ||
      typeof p.idInterno !== 'string' ||
      !Number.isInteger(p.lector) ||
      !Number.isInteger(p.capacidad) ||
      !Array.isArray(p.ramales) ||
      !p.ramales.every((r) => typeof r === 'string')
    )
      throw new Error('Posición inválida en el archivo.');
  if (c.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR') {
    if (!Array.isArray(c.intercambiosExteriores))
      throw new Error('Faltan intercambios exteriores.');
    return c;
  }
  for (const v of c.viajes)
    if (
      !v ||
      typeof v.id !== 'string' ||
      typeof v.ramal !== 'string' ||
      typeof v.entrada !== 'string' ||
      !['llegada', 'salidaProgramada', 'desembarque', 'abordaje', 'intercambio'].every((k) =>
        Number.isFinite(v[k]),
      )
    )
      throw new Error('Viaje inválido en el archivo.');
  return c;
}
export function LaboratorioEscenarios({ casoInicial = null }) {
  const [caso, setCaso] = useState(null),
    [resultado, setResultado] = useState(null),
    [referencia, setReferencia] = useState(null);
  const [vista, setVista] = useState('preparar');
  const [paso, setPaso] = useState(0),
    [seleccion, setSeleccion] = useState(''),
    [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const [viaje, setViaje] = useState(nuevoViaje),
    [editando, setEditando] = useState(null),
    [firmaEjecutada, setFirmaEjecutada] = useState('');
  const [desplazamientoExterior, setDesplazamientoExterior] = useState(0),
    [factorExterior, setFactorExterior] = useState(1);
  const tituloRecorrido = useRef(null);
  useEffect(() => {
    if (vista === 'ejecucion' && resultado) tituloRecorrido.current?.focus();
  }, [vista, resultado]);
  useEffect(() => {
    if (casoInicial) aceptar(casoInicial);
  }, [casoInicial]);
  const vivo = useRef(false),
    lock = useRef(false),
    controller = useRef(null),
    contador = useRef(0);
  useEffect(() => {
    vivo.current = true;
    return () => {
      vivo.current = false;
      contador.current++;
      controller.current?.abort();
    };
  }, []);
  async function solicitar(path, body) {
    if (lock.current) return null;
    lock.current = true;
    setBusy(true);
    setError('');
    const turno = ++contador.current;
    const c = new AbortController();
    controller.current = c;
    let agotado = false;
    const timer = setTimeout(() => {
      agotado = true;
      c.abort();
    }, 60000);
    try {
      const r = await apiFetch(path, {
        method: body ? 'POST' : 'GET',
        headers: body ? { 'Content-Type': 'application/json' } : undefined,
        body: body ? JSON.stringify(body) : undefined,
        signal: c.signal,
        cache: 'no-store',
      });
      const text = await r.text();
      let d;
      try {
        d = JSON.parse(text);
      } catch {
        throw new Error(`Respuesta inválida (HTTP ${r.status}).`);
      }
      if (!r.ok) throw new Error(d.mensaje || `HTTP ${r.status}`);
      return vivo.current && contador.current === turno ? d : null;
    } catch (e) {
      if (vivo.current && contador.current === turno)
        setError(
          agotado
            ? 'La evaluación superó 60 segundos. No se modificó la operación; el servidor puede seguir terminándola.'
            : e.message,
        );
      return null;
    } finally {
      clearTimeout(timer);
      if (vivo.current && contador.current === turno) {
        lock.current = false;
        setBusy(false);
      }
    }
  }
  function aceptar(c) {
    setVista('preparar');
    setCaso(c);
    setResultado(null);
    setSeleccion('');
    setPaso(0);
    setViaje(nuevoViaje());
    setEditando(null);
    setError('');
  }
  async function plantilla() {
    if (
      caso &&
      !window.confirm(
        '¿Reemplazar el caso en edición con el catálogo actual? Guarda primero si quieres conservarlo.',
      )
    )
      return;
    const c = await solicitar('/api/experimentos/plantilla');
    if (c) aceptar(c);
  }
  async function ejecutar(casoElegido = caso) {
    if (!casoElegido || lock.current) return;
    if (editando !== null || viaje.id.trim()) {
      setError('Guarda o descarta el viaje del formulario antes de ejecutar.');
      return;
    }
    const copia = JSON.parse(JSON.stringify(casoElegido));
    if (copia.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR') {
      copia.intercambiosExteriores = copia.intercambiosExteriores.map((x) => {
        const inicio = x.inicioRelativoMinutos + Number(desplazamientoExterior || 0);
        const duracion = x.duracionSegundos * Number(factorExterior || 1);
        return {
          ...x,
          inicioRelativoMinutos: inicio,
          finRelativoMinutos: inicio + duracion / 60,
          duracionSegundos: duracion,
        };
      });
      copia.horizonte = Math.max(
        copia.horizonte,
        ...copia.intercambiosExteriores.map((x) => x.finRelativoMinutos + 1),
      );
    }
    const r = await solicitar('/api/experimentos/ejecutar', copia);
    if (r) {
      if (r.version !== 1 || !Array.isArray(r.pasos) || !r.pasos.length) {
        setError('Resultado experimental incompatible.');
        return;
      }
      setResultado(r);
      setFirmaEjecutada(JSON.stringify(copia));
      setPaso(0);
      setSeleccion('');
      setVista('ejecucion');
    }
  }
  async function importar(e) {
    const f = e.target.files?.[0];
    e.target.value = '';
    if (!f || lock.current) return;
    if (f.size > 250000) {
      setError('El caso debe ocupar menos de 250 KB.');
      return;
    }
    if (caso && !window.confirm('¿Reemplazar el caso en edición por este archivo?')) return;
    lock.current = true;
    setBusy(true);
    setError('');
    try {
      const c = revisar(JSON.parse(await f.text()));
      if (vivo.current) aceptar(c);
    } catch (e) {
      if (vivo.current) setError(e.message);
    } finally {
      lock.current = false;
      if (vivo.current) setBusy(false);
    }
  }
  function campo(k, v) {
    setCaso((c) => ({ ...c, [k]: v }));
  }
  function agregar(e) {
    e.preventDefault();
    if (caso.viajes.some((v, i) => i !== editando && v.id === viaje.id.trim())) {
      setError('El ID de viaje ya existe.');
      return;
    }
    const registro = { ...viaje, id: viaje.id.trim() };
    if (
      !registro.id ||
      !registro.ramal ||
      !caso.puntos.some((p) => p.codigo === registro.entrada && p.ramales.includes(registro.ramal))
    ) {
      setError('Completa el ID, la ruta y una entrada compatible.');
      return;
    }
    setCaso((c) => ({
      ...c,
      viajes:
        editando === null
          ? [...c.viajes, registro]
          : c.viajes.map((v, i) => (i === editando ? registro : v)),
    }));
    setViaje(nuevoViaje());
    setEditando(null);
    setError('');
  }
  const borradorPendiente = editando !== null || Boolean(viaje.id.trim());
  const rutas = [...new Set((caso?.puntos || []).flatMap((p) => p.ramales))];
  const actual = resultado?.pasos[paso];
  const unidades = (resultado?.caso.viajes || [])
    .filter((v) => actual?.unidades[v.id])
    .map((v) => [v.id, actual.unidades[v.id]]);
  const unidad = unidades.find(([id]) => id === seleccion) || unidades[0];
  const cambiado = resultado && JSON.stringify(caso) !== firmaEjecutada;
  const indicadores = [
    ['esperaMediaCompletos', 'Espera media (completos)'],
    ['retrasoMedioSalida', 'Retraso medio de salida'],
    ['retrasoMaximoSalida', 'Retraso máximo de salida'],
    ['permanenciaMediaCompletos', 'Permanencia media (completos)'],
  ];
  return (
    <section className="lab">
      <header>
        <p className="lab-eyebrow">Simulación · Escenarios</p>
        <h2>¿Qué pasaría si…?</h2>
        <p>Prepara un caso reproducible, cambia una condición y observa sus efectos.</p>
      </header>
      <nav className="lab-flow" aria-label="Secciones del laboratorio">
        <button
          type="button"
          aria-pressed={vista === 'preparar'}
          onClick={() => setVista('preparar')}
        >
          1 · Preparar escenario
        </button>
        <button
          type="button"
          disabled={!caso || caso.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR'}
          aria-pressed={vista === 'comparar'}
          onClick={() => setVista('comparar')}
        >
          2 · Comparar opciones
        </button>
        <button
          type="button"
          disabled={!resultado}
          aria-pressed={vista === 'ejecucion'}
          onClick={() => setVista('ejecucion')}
        >
          3 · Ver qué pasó
        </button>
      </nav>
      {caso && (
        <p className="lab-context">
          {caso.nombre} ·{' '}
          {caso.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR'
            ? `${caso.intercambiosExteriores?.length || 0} intercambios exteriores`
            : `${caso.viajes.length} viajes`}{' '}
          · horizonte {fmt(caso.horizonte)} min · umbral del borrador {fmt(caso.umbral)} min.
        </p>
      )}
      {caso?.analisisHistorico && (
        <aside className="lab-notice">
          <strong>Bloque histórico reproducible</strong>
          <p>
            Se cargó el estado inicial del bloque y la trazabilidad de sus eventos. Se comparan base
            reproducida, estrés y estrés con medida.
          </p>
          <p className="text-xs">
            Estado inicial: {caso.analisisHistorico.estadoInicial?.length ?? 0} unidades · eventos
            trazables: {caso.analisisHistorico.trazabilidad?.length ?? 0}.
          </p>
          {caso.analisisHistorico.recomendacion && (
            <p className="text-xs">
              Resultado:{' '}
              {caso.analisisHistorico.recomendacion.conclusion === 'MEDIDA_FAVORABLE'
                ? 'la medida mejora el estrés bajo estos supuestos.'
                : 'la medida no supera el estrés bajo estos supuestos.'}
            </p>
          )}
        </aside>
      )}
      {caso?.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR' && (
        <aside className="lab-notice">
          <strong>Escenario compuesto de observación manual</strong>
          <p>
            El motor conserva llegada exterior, intercambio activo y liberación del punto como
            estados independientes. No agrega llegadas a terminal, abordaje interno ni horarios
            programados.
          </p>
        </aside>
      )}
      {busy && (
        <p role="status">Procesando la solicitud. Puedes cambiar de sección mientras termina.</p>
      )}
      {error && (
        <p className="lab-error" role="alert">
          {error}
        </p>
      )}
      <div hidden={vista !== 'preparar'}>
        <div className="lab-actions">
          <button disabled={busy} onClick={plantilla}>
            Nuevo desde catálogo
          </button>
          <label className="lab-import">
            Importar caso JSON
            <input
              type="file"
              accept=".json,application/json"
              disabled={busy}
              onChange={importar}
            />
          </label>
          {caso && (
            <>
              <button
                disabled={busy || borradorPendiente}
                onClick={() => descargar('sotransco-caso.json', caso)}
              >
                Guardar caso
              </button>
              <button
                disabled={busy || borradorPendiente}
                onClick={() => {
                  setCaso((c) => ({
                    ...JSON.parse(JSON.stringify(c)),
                    nombre: c.nombre + ' · alternativa',
                  }));
                  setResultado(null);
                }}
              >
                Duplicar como alternativa
              </button>
            </>
          )}
        </div>
        <details className="lab-help">
          <summary>Guardar y conservar los escenarios</summary>
          <p>
            El laboratorio usa su propio reloj y unidades. No escribe en la bitácora real ni
            modifica la sesión manual o Settings. Las duraciones son supuestos del caso, no
            mediciones RFID automáticas. Guarda el caso y la evidencia antes de salir de Simulación
            o recargar la página.
          </p>
        </details>
        {!caso ? (
          <p className="lab-empty">
            Carga el catálogo actual o importa un escenario guardado para comenzar.
          </p>
        ) : caso.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR' ? (
          <>
            <section className="lab-panel">
              <h3>Pares exteriores reconstruidos</h3>
              <div
                className="lab-table"
                tabIndex={0}
                role="region"
                aria-label="Intercambios exteriores observados"
              >
                <table>
                  <thead>
                    <tr>
                      <th>Recorrido</th>
                      <th>Sentido</th>
                      <th>UID</th>
                      <th>Lector</th>
                      <th>Inicio relativo</th>
                      <th>Fin relativo</th>
                      <th>Duración</th>
                    </tr>
                  </thead>
                  <tbody>
                    {(caso.intercambiosExteriores || []).map((v) => (
                      <tr key={v.recorridoId}>
                        <td>{v.recorridoId}</td>
                        <td>{v.sentido}</td>
                        <td>{v.uidTag}</td>
                        <td>{v.idLector}</td>
                        <td>{fmt(v.inicioRelativoMinutos)} min</td>
                        <td>{fmt(v.finRelativoMinutos)} min</td>
                        <td>{fmt(v.duracionSegundos)} s</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          </>
        ) : (
          <>
            <fieldset disabled={busy} className="lab-form">
              <legend>Condiciones del caso</legend>
              <label>
                Nombre
                <input
                  maxLength={120}
                  value={caso.nombre}
                  onChange={(e) => campo('nombre', e.target.value)}
                />
              </label>
              <label>
                Origen de los supuestos
                <input
                  maxLength={500}
                  value={caso.procedencia}
                  onChange={(e) => campo('procedencia', e.target.value)}
                  placeholder="Hipotético, observación de campo, fecha…"
                />
              </label>
              <label>
                Tiempo que quieres simular · min
                <input
                  type="number"
                  min="1"
                  max="1440"
                  value={caso.horizonte}
                  onChange={(e) => campo('horizonte', Number(e.target.value))}
                />
              </label>
              <label>
                Umbral de descanso corto · min
                <input
                  type="number"
                  min="0"
                  max="120"
                  step="any"
                  value={caso.umbral}
                  onChange={(e) => campo('umbral', Number(e.target.value))}
                />
              </label>
            </fieldset>
            <details className="lab-panel">
              <summary>Posiciones disponibles · {caso.puntos.length}</summary>
              <p>
                Retirar una posición representa una indisponibilidad durante todo el caso. Reasigna
                las entradas que la usaban; el laboratorio no inventa otra llegada.
              </p>
              {caso.puntos.map((p, i) => (
                <div className="lab-point" key={p.idInterno}>
                  <strong>{p.codigo}</strong>
                  <span>{p.ramales.map(ruta).join(' / ')}</span>
                  <label>
                    Capacidad
                    <input
                      type="number"
                      min="1"
                      max="100"
                      disabled={busy}
                      value={p.capacidad}
                      onChange={(e) =>
                        campo(
                          'puntos',
                          caso.puntos.map((x, j) =>
                            j === i ? { ...x, capacidad: Number(e.target.value) } : x,
                          ),
                        )
                      }
                    />
                  </label>
                  <button
                    disabled={busy}
                    onClick={() =>
                      campo(
                        'puntos',
                        caso.puntos.filter((_, j) => j !== i),
                      )
                    }
                  >
                    Retirar del caso
                  </button>
                </div>
              ))}
            </details>
            <section className="lab-panel">
              <h3>Programa de llegadas</h3>
              <p>
                Cada ID identifica un viaje independiente. Todos los tiempos están en minutos;
                llegada y salida son tiempos absolutos, las fases son duraciones.
              </p>
              <form onSubmit={agregar}>
                <fieldset
                  disabled={busy || (editando === null && caso.viajes.length >= 60)}
                  className="lab-form"
                >
                  <legend>{editando === null ? 'Añadir viaje' : 'Editar viaje'}</legend>
                  <label>
                    ID de viaje
                    <input
                      required
                      maxLength={60}
                      value={viaje.id}
                      onChange={(e) => setViaje((v) => ({ ...v, id: e.target.value }))}
                    />
                  </label>
                  <label>
                    Ruta
                    <select
                      required
                      value={viaje.ramal}
                      onChange={(e) =>
                        setViaje((v) => ({ ...v, ramal: e.target.value, entrada: '' }))
                      }
                    >
                      <option value="">Selecciona</option>
                      {rutas.map((r) => (
                        <option key={r} value={r}>
                          {ruta(r)}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label>
                    Entrada (andén o carril)
                    <select
                      required
                      value={viaje.entrada}
                      onChange={(e) => setViaje((v) => ({ ...v, entrada: e.target.value }))}
                    >
                      <option value="">Selecciona</option>
                      {caso.puntos
                        .filter((p) => p.ramales.includes(viaje.ramal))
                        .map((p) => (
                          <option key={p.codigo}>{p.codigo}</option>
                        ))}
                    </select>
                  </label>
                  {[
                    ['llegada', 'Llegada'],
                    ['salidaProgramada', 'Salida prevista'],
                    ['desembarque', 'Duración desembarque'],
                    ['abordaje', 'Duración abordaje'],
                    ['intercambio', 'Duración intercambio C/K'],
                  ]
                    .filter(
                      ([k]) =>
                        ['llegada', 'salidaProgramada'].includes(k) ||
                        (viaje.ramal &&
                          (esIntercambio(viaje.ramal)
                            ? k === 'intercambio'
                            : viaje.ramal === 'RUTA_53G'
                              ? k === 'abordaje'
                              : k !== 'intercambio')),
                    )
                    .map(([k, label]) => (
                      <label key={k}>
                        {label}
                        <input
                          required
                          type="number"
                          step="any"
                          min={k === 'llegada' || k === 'salidaProgramada' ? 0 : 0.01}
                          value={viaje[k]}
                          onChange={(e) => setViaje((v) => ({ ...v, [k]: Number(e.target.value) }))}
                        />
                      </label>
                    ))}
                  <button type="submit">
                    {editando === null ? 'Añadir viaje' : 'Guardar cambios del viaje'}
                  </button>
                </fieldset>
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => {
                    setViaje(nuevoViaje());
                    setEditando(null);
                    setError('');
                  }}
                >
                  Descartar cambios del formulario
                </button>
              </form>
              <div className="lab-table" tabIndex={0} role="region" aria-label="Viajes programados">
                <table>
                  <thead>
                    <tr>
                      <th>Viaje / ruta</th>
                      <th>Entrada</th>
                      <th>Llegada</th>
                      <th>Salida</th>
                      <th>Tiempo de servicio</th>
                      <th>Acciones</th>
                    </tr>
                  </thead>
                  <tbody>
                    {caso.viajes.map((v, i) => (
                      <tr key={v.id}>
                        <td>
                          {v.id} · {ruta(v.ramal)}
                        </td>
                        <td>{v.entrada}</td>
                        <td>{fmt(v.llegada)}</td>
                        <td>{fmt(v.salidaProgramada)}</td>
                        <td>{servicio(v)}</td>
                        <td>
                          <button
                            disabled={busy || borradorPendiente}
                            onClick={() => {
                              setViaje({ ...v });
                              setEditando(i);
                            }}
                          >
                            Editar
                          </button>{' '}
                          <button
                            disabled={busy || borradorPendiente}
                            onClick={() =>
                              campo(
                                'viajes',
                                caso.viajes.filter((_, j) => j !== i),
                              )
                            }
                          >
                            Quitar
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <p>
                Guarda o descarta los cambios del formulario antes de ejecutar o guardar el caso.
                Editar conserva el orden de las llegadas empatadas. Se usan solo las duraciones que
                corresponden al flujo de la ruta.
              </p>
            </section>
            <button
              className="lab-primary"
              disabled={busy || borradorPendiente || !caso.viajes.length}
              onClick={() => ejecutar()}
            >
              {busy ? 'Evaluando…' : 'Ejecutar y ver recorrido'}
            </button>{' '}
            <button
              type="button"
              disabled={busy || borradorPendiente || !caso.viajes.length}
              onClick={() => setVista('comparar')}
            >
              Comparar opciones de descanso
            </button>
          </>
        )}
      </div>
      {caso && (
        <div hidden={vista !== 'comparar'}>
          <ComparadorUmbrales
            caso={caso}
            busy={busy}
            pendiente={borradorPendiente}
            solicitar={solicitar}
            onPreparar={() => setVista('preparar')}
            onVer={ejecutar}
          />
        </div>
      )}
      <div hidden={vista !== 'ejecucion'}>
        {referencia && (
          <p className="lab-notice">
            Referencia de comparación: {referencia.caso.nombre}. Guarda la evidencia antes de
            recargar la página.
            <button onClick={() => setReferencia(null)}>Quitar referencia</button>
          </p>
        )}
        {resultado && (
          <section className="lab-results">
            <h3 ref={tituloRecorrido} tabIndex={-1}>
              Recorrido · {resultado.caso.nombre}
            </h3>
            <p>
              Umbral usado: {fmt(resultado.caso.umbral)} min · horizonte:{' '}
              {fmt(resultado.caso.horizonte)} min.
            </p>
            {cambiado && (
              <p className="lab-notice">
                Esta ejecución utiliza condiciones distintas del borrador actual. Sus datos se
                indican aquí; el borrador sigue intacto.
              </p>
            )}
            <details className="lab-panel">
              <summary>Resumen de la ejecución y evidencia</summary>
              <div className="lab-actions">
                <button
                  onClick={() => {
                    if (!referencia || window.confirm('¿Reemplazar la referencia anterior?'))
                      setReferencia(resultado);
                  }}
                >
                  Usar resultado como referencia
                </button>
                <button
                  onClick={() =>
                    descargar('sotransco-experimento.json', { version: 1, referencia, resultado })
                  }
                >
                  Guardar evidencia completa
                </button>
              </div>
              <div className="lab-cards">
                {(resultado.resumen.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR'
                  ? [
                      ['intercambiosExteriores', 'Intercambios'],
                      ['despachos', 'Liberaciones'],
                      ['intercambioExteriorMediaSegundos', 'Media intercambio · s'],
                      ['esperaMediaExteriorMinutos', 'Espera exterior · min'],
                    ]
                  : [
                      ['llegadas', 'Llegadas'],
                      ['despachos', 'Despachos'],
                      ['abiertos', 'Sin terminar'],
                      ['maxColaTotal', 'Máximo en colas'],
                    ]
                ).map(([k, l]) => (
                  <div key={k}>
                    <strong>{fmt(resultado.resumen[k])}</strong>
                    <span>{l}</span>
                  </div>
                ))}
              </div>
              {resultado.resumen.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR' ? (
                <div
                  className="lab-table"
                  role="region"
                  tabIndex={0}
                  aria-label="Resultado de intercambios exteriores"
                >
                  <table>
                    <thead>
                      <tr>
                        <th>Recorrido</th>
                        <th>Sentido</th>
                        <th>Llegada observada</th>
                        <th>Inicio calculado</th>
                        <th>Fin calculado</th>
                        <th>Espera</th>
                      </tr>
                    </thead>
                    <tbody>
                      {resultado.porViaje.map((v) => (
                        <tr key={v.id}>
                          <td>{v.recorridoId}</td>
                          <td>{v.sentido}</td>
                          <td>{fmt(v.llegadaObservada)} min</td>
                          <td>{fmt(v.inicioCalculado)} min</td>
                          <td>{fmt(v.finCalculado)} min</td>
                          <td>{fmt(v.esperaExterior)} min</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              ) : (
                <div
                  className="lab-table"
                  role="region"
                  tabIndex={0}
                  aria-label="Comparación de resultados"
                >
                  <table>
                    <thead>
                      <tr>
                        <th>Indicador</th>
                        <th>Este caso · min</th>
                        <th>Referencia · min</th>
                      </tr>
                    </thead>
                    <tbody>
                      {indicadores.map(([k, l]) => (
                        <tr key={k}>
                          <th>{l}</th>
                          <td>{fmt(resultado.resumen[k])}</td>
                          <td>{fmt(referencia?.resumen[k])}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
              <p className="lab-notice">
                {resultado.resumen.tipoEscenario === 'OBSERVACION_MANUAL_EXTERIOR'
                  ? 'Los intervalos se calculan por lector y capacidad. IDA y REGRESO conservan sus puntos exteriores y no se mezclan con el flujo interno.'
                  : `Las medias usan solo viajes completados. Revisa los pendientes antes de comparar: referencia ${referencia ? referencia.resumen.abiertos : '—'}; este caso ${resultado.resumen.abiertos}. Cambiar demanda, duración del caso o tiempos de servicio cambia las condiciones; estos resultados no prueban por sí solos una mejora de política.`}
              </p>
            </details>
            <h3>Avanza para ver lo que ocurrió</h3>
            <div className="lab-actions">
              <button disabled={paso <= 0} onClick={() => setPaso((p) => p - 1)}>
                Anterior
              </button>
              <label className="lab-slider">
                Paso {paso + 1} / {resultado.pasos.length}
                <input
                  type="range"
                  min="0"
                  max={resultado.pasos.length - 1}
                  value={paso}
                  onChange={(e) => setPaso(Number(e.target.value))}
                />
              </label>
              <button
                disabled={paso >= resultado.pasos.length - 1}
                onClick={() => setPaso((p) => p + 1)}
              >
                Siguiente
              </button>
              <strong>{fmt(actual.minuto)} min</strong>
            </div>
            <div className="lab-step-story" aria-live="polite">
              <strong>En este momento</strong>
              <p>{relato(actual, paso)}</p>
            </div>
            <div className="lab-focus">
              <div className="lab-units">
                {unidades.map(([id, u]) => (
                  <button
                    key={id}
                    aria-pressed={unidad?.[0] === id}
                    onClick={() => setSeleccion(id)}
                  >
                    <strong>
                      {id} · {ruta(u.ramal)}
                    </strong>
                    <span>{estado(u.estado)}</span>
                    <small>{ubicacionLegible(u.ubicacion)}</small>
                  </button>
                ))}
                {!unidades.length && <p>Todavía no hay llegadas.</p>}
              </div>
              <article className="lab-panel">
                {unidad ? (
                  <>
                    <p className="lab-eyebrow">Enfoque · lectura del escenario</p>
                    <h3>
                      {unidad[0]} · {ruta(unidad[1].ramal)}
                    </h3>
                    <p>Estado: {estado(unidad[1].estado)}</p>
                    <p>Ubicación: {ubicacionLegible(unidad[1].ubicacion)}</p>
                    <p>Salida prevista: {fmt(unidad[1].salidaProgramada)} min</p>
                    {unidad[1].descansoHasta != null && (
                      <p>Descanso hasta: {fmt(unidad[1].descansoHasta)} min</p>
                    )}
                  </>
                ) : (
                  <p>Selecciona una unidad cuando haya llegado.</p>
                )}
                <details>
                  <summary>Ver colas y eventos del paso</summary>
                  <h4>Colas en este instante</h4>
                  {Object.entries(actual.colas).map(([g, ids]) => (
                    <p key={g}>
                      {GRUPOS[g] || g}: {ids.join(' → ') || 'Sin espera'}
                    </p>
                  ))}
                  <h4>Eventos de este paso</h4>
                  {actual.eventos.map((h, i) => (
                    <p key={i}>
                      {h.idBus} · {EVENTOS[h.evento] || estado(h.evento)} ·{' '}
                      {ubicacionLegible(h.ubicacion)}
                    </p>
                  ))}
                  {!actual.eventos.length && <p>Sin transición en este paso.</p>}
                </details>
              </article>
            </div>
            <details className="lab-panel">
              <summary>Ocupación de posiciones durante el escenario</summary>
              <div className="lab-cards">
                {resultado.ocupacion.map((p) => (
                  <div key={p.posicion}>
                    <strong>{fmt(p.utilizacion * 100)} %</strong>
                    <span>{p.posicion}</span>
                    <small>{fmt(p.minutosUnidad)} minutos-unidad</small>
                  </div>
                ))}
              </div>
            </details>
            <details className="lab-panel">
              <summary>Detalle por viaje</summary>
              {resultado.porViaje.map((v) => (
                <p key={v.id}>
                  {v.id}: {v.completo ? 'completo' : 'sin terminar'} · espera acumulada{' '}
                  {fmt(v.esperaAcumulada)} min · retraso de salida {fmt(v.retrasoSalida)} min
                </p>
              ))}
            </details>
          </section>
        )}
      </div>
      <fieldset disabled={busy} className="lab-form">
        <legend>Variación del escenario</legend>
        <label>
          Desplazamiento de llegada · min
          <input
            type="number"
            step="any"
            value={desplazamientoExterior}
            onChange={(e) => setDesplazamientoExterior(Number(e.target.value))}
          />
        </label>
        <label>
          Factor de duración
          <input
            type="number"
            min="0.01"
            step="0.01"
            value={factorExterior}
            onChange={(e) => setFactorExterior(Number(e.target.value))}
          />
        </label>
        <p>
          El fin se recalcula con la duración y la disponibilidad del lector; no se impone el fin
          observado.
        </p>
      </fieldset>
      <button className="lab-primary" disabled={busy} onClick={() => ejecutar()}>
        Ejecutar escenario exterior
      </button>
    </section>
  );
}
