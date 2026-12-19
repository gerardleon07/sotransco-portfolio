import { fechaHora } from '../../utils/formatoRegional.js';
import { LaboratorioEscenarios } from '../laboratorio/LaboratorioEscenarios.jsx';
import { useEffect, useRef, useState } from 'react';
import { useOperacionSimulada } from './useOperacionSimulada.js';
import {
  ACCIONES,
  ESTADOS,
  EVENTOS,
  GRUPOS,
  activa,
  enBahia,
  grupoAdmite,
  interpretarHito,
  minuto,
  rutaLegible,
  tono,
  ubicacionLegible,
  unidadesDe,
} from '../../utils/operacionVista.js';

function EstadoUnidad({ unidad }) {
  return (
    <span className={`op-badge op-${tono(unidad.estado)}`}>
      {ESTADOS[unidad.estado] || unidad.estado}
    </span>
  );
}

function NuevaSesion({ deshabilitado, enviando, onConfirmar }) {
  const [abierto, setAbierto] = useState(false);
  const abrir = useRef(null);
  const cancelar = useRef(null);
  useEffect(() => {
    if (abierto) cancelar.current?.focus();
  }, [abierto]);
  function cerrar() {
    setAbierto(false);
    abrir.current?.focus();
  }
  return (
    <div className="op-reset">
      <button
        className="op-btn op-quiet"
        type="button"
        ref={abrir}
        disabled={deshabilitado}
        aria-expanded={abierto}
        aria-controls="op-confirmar-sesion"
        onClick={() => setAbierto((v) => !v)}
      >
        Nueva sesión
      </button>
      {abierto && (
        <div
          className="op-reset-confirm"
          id="op-confirmar-sesion"
          onKeyDown={(e) => {
            if (e.key === 'Escape' && !enviando) cerrar();
          }}
        >
          <strong>¿Comenzar una sesión nueva?</strong>
          <p>Se reinician el reloj, las posiciones y las colas de la sesión actual.</p>
          <div className="op-actions">
            <button
              className="op-btn"
              type="button"
              ref={cancelar}
              disabled={enviando}
              onClick={cerrar}
            >
              Cancelar
            </button>
            <button
              className="op-btn op-danger"
              type="button"
              disabled={deshabilitado}
              onClick={async () => {
                const resultado = await onConfirmar();
                if (resultado.ok) cerrar();
              }}
            >
              Crear sesión
            </button>
          </div>
        </div>
      )}
    </div>
  );
}

function LlegadaSimulada({
  estado,
  catalogos,
  unidades,
  habilitado,
  enviando,
  registrar,
  onSeleccionar,
}) {
  const [idBus, setIdBus] = useState('');
  const [idAnden, setIdAnden] = useState('');
  const [salida, setSalida] = useState('');
  const [errorLocal, setErrorLocal] = useState('');
  const formRef = useRef(null);
  const activos = new Set(unidades.filter(activa).map((u) => u.id));
  const disponibles = catalogos.autobuses.filter((b) => !activos.has(String(b.id)));
  const bus = disponibles.find((b) => String(b.id) === idBus);
  const puntos = bus ? catalogos.andenes.filter((a) => grupoAdmite(a.grupo, bus.ramal)) : [];
  const punto = puntos.find((a) => a.idAnden === idAnden);
  const salidaValida =
    salida.trim() === '' || (Number.isFinite(Number(salida)) && Number(salida) >= 0);
  const puedeEnviar = habilitado && bus && punto && salidaValida;
  async function enviar(e) {
    e.preventDefault();
    setErrorLocal('');
    if (!puedeEnviar) {
      setErrorLocal('Selecciona una unidad y una referencia válidas.');
      return;
    }
    const cuerpo = {
      idAutobus: idBus,
      idAnden,
      eventoLogico: 'LLEGADA_BUS',
      sesionId: estado.sesionId,
    };
    if (salida.trim() !== '') cuerpo.salidaProgramada = Number(salida);
    const resultado = await registrar(
      cuerpo,
      `Llegada del bus ${idBus} registrada en la sesión simulada.`,
    );
    if (resultado.ok) {
      onSeleccionar(idBus);
      setIdBus('');
      setIdAnden('');
      setSalida('');
      if (formRef.current) formRef.current.open = false;
    }
  }
  return (
    <details className="op-arrival" ref={formRef}>
      <summary>Registrar llegada</summary>
      <p className="op-help">
        Indica el punto donde llega la unidad. Después podrás operarla desde su ficha.
      </p>
      <form onSubmit={enviar} className="op-arrival-form">
        <label className="op-field">
          Autobús
          <select
            value={bus ? idBus : ''}
            required
            disabled={!habilitado}
            onChange={(e) => {
              setIdBus(e.target.value);
              setIdAnden('');
              setErrorLocal('');
            }}
          >
            <option value="">Selecciona una unidad</option>
            {disponibles.map((b) => (
              <option key={b.id} value={String(b.id)}>
                {b.nombre && b.nombre !== b.id ? `${b.nombre} · ` : ''}
                {b.id} · {b.placa} · {rutaLegible(b.ramal)}
              </option>
            ))}
          </select>
        </label>
        <label className="op-field">
          Referencia de entrada
          <select
            value={punto ? idAnden : ''}
            required
            disabled={!habilitado || !bus}
            onChange={(e) => setIdAnden(e.target.value)}
          >
            <option value="">Selecciona un punto</option>
            {puntos.map((a) => (
              <option key={a.idAnden} value={a.idAnden}>
                {a.nombre && a.nombre !== a.idAnden ? `${a.nombre} · ` : ''}
                {a.idAnden} · Lector {a.idLector}
              </option>
            ))}
          </select>
        </label>
        <label className="op-field">
          Salida programada · opcional
          <input
            type="number"
            min="0"
            step="any"
            value={salida}
            disabled={!habilitado}
            aria-describedby="op-ayuda-salida"
            aria-invalid={!salidaValida}
            placeholder="Usar configuración de la sesión"
            onChange={(e) => setSalida(e.target.value)}
          />
        </label>
        <button className="op-btn" type="submit" disabled={!puedeEnviar}>
          {enviando ? 'Enviando…' : 'Registrar llegada'}
        </button>
      </form>
      <p id="op-ayuda-salida" className="op-help">
        La salida es un minuto absoluto del reloj simulado. Si lo dejas vacío, el motor utiliza
        llegada + {minuto(estado.parametros?.salidaTrasLlegadaMinutos)} min. En 53-A y 53-J, el
        lector identifica la referencia de entrada; el desembarque ocurre en bahía.
      </p>
      {!disponibles.length && (
        <p className="op-help">No hay unidades disponibles para iniciar otro recorrido.</p>
      )}
      {bus && !puntos.length && (
        <p className="op-help">No hay referencias activas del grupo de esta ruta.</p>
      )}
      {(!salidaValida || errorLocal) && (
        <p role="alert" className="op-inline-error">
          {errorLocal || 'La salida debe ser un número mayor o igual a cero.'}
        </p>
      )}
    </details>
  );
}

function Bitacora({ estado, catalogos, idSeleccionado }) {
  const [soloUnidad, setSoloUnidad] = useState(false);
  const hitos = estado.bitacoraMotor.map(interpretarHito);
  const filtrados = soloUnidad ? hitos.filter((h) => h.idBus === idSeleccionado) : hitos;
  const visibles = filtrados.slice(-100).reverse();
  return (
    <section className="op-log-panel" aria-labelledby="op-bitacora-titulo">
      <div className="op-section-head">
        <div>
          <h3 id="op-bitacora-titulo">Bitácora de la sesión</h3>
          <p>Ubicación registrada en cada evento · más reciente primero</p>
        </div>
        <label className="op-check">
          <input
            type="checkbox"
            checked={soloUnidad}
            disabled={!idSeleccionado}
            onChange={(e) => setSoloUnidad(e.target.checked)}
          />{' '}
          Solo bus seleccionado
        </label>
      </div>
      <ol className="op-log">
        {visibles.map((h) => (
          <li key={h.indice}>
            {h.evento ? (
              <>
                <span className="op-log-time">{minuto(h.minuto)} min</span>
                <div>
                  <strong>
                    Bus {h.idBus} · {EVENTOS[h.evento] || h.evento}
                  </strong>
                  <p>Ubicación del evento: {ubicacionLegible(h.ubicacion, catalogos.andenes)}</p>
                  <small>{ESTADOS[h.estado] || h.estado}</small>
                </div>
              </>
            ) : (
              <code className="op-log-raw">{h.original}</code>
            )}
          </li>
        ))}
      </ol>
      {!visibles.length && (
        <p className="op-empty">
          Todavía no hay eventos{soloUnidad ? ' de esta unidad' : ' en esta sesión'}.
        </p>
      )}
      {filtrados.length > 100 && (
        <p className="op-help">Se muestran los últimos 100 eventos de esta selección.</p>
      )}
    </section>
  );
}

function DetalleUnidad({ unidad, estado, catalogos, habilitado, enviando, registrar }) {
  const acciones = unidad.acciones;
  const tituloRef = useRef(null);
  async function ejecutar(accion) {
    const resultado = await registrar(
      {
        idAutobus: unidad.id,
        eventoLogico: accion,
        sesionId: estado.sesionId,
        // El backend resuelve la referencia vigente; no se vuelve a elegir un andén.
      },
      `${ACCIONES[accion]} · bus ${unidad.id}: confirmado.`,
    );
    if (resultado.ok) tituloRef.current?.focus({ preventScroll: true });
  }
  const referencia = catalogos.andenes.find((a) => a.idAnden === unidad.referencia);
  const restante = Number.isFinite(unidad.salidaProgramada)
    ? unidad.salidaProgramada - estado.tiempoActual
    : null;
  return (
    <article className="op-detail" aria-labelledby="op-unidad-titulo">
      <p className="op-eyebrow">Unidad seleccionada</p>
      <div className="op-detail-title">
        <h3 id="op-unidad-titulo" tabIndex={-1} ref={tituloRef}>
          Bus {unidad.id}
        </h3>
        <span className="op-route">{rutaLegible(unidad.ramal)}</span>
      </div>
      <p className="op-muted op-unit-name">
        {[unidad.nombre !== unidad.id ? unidad.nombre : null, unidad.placa]
          .filter(Boolean)
          .join(' · ') || 'Sin placa informada'}
      </p>
      <EstadoUnidad unidad={unidad} />
      <dl className="op-metadata">
        <div>
          <dt>Ubicación actual</dt>
          <dd>{ubicacionLegible(unidad.ubicacion, catalogos.andenes)}</dd>
        </div>
        <div>
          <dt>Salida prevista</dt>
          <dd>{minuto(unidad.salidaProgramada)} min</dd>
        </div>
        <div>
          <dt>
            {restante !== null && restante < 0 ? 'Salida prevista superada' : 'Tiempo hasta salida'}
          </dt>
          <dd>{restante === null ? '—' : `${minuto(Math.abs(restante))} min`}</dd>
        </div>
      </dl>
      {unidad.estado === 'DESCANSANDO' && (
        <p className="op-context">
          Descansa en {ubicacionLegible(unidad.ubicacion, catalogos.andenes)}. Fin de descanso:
          minuto {minuto(unidad.descansoHasta)}. La asignación posterior la realiza el motor cuando
          corresponda y haya espacio.
        </p>
      )}
      {unidad.estado === 'EN_ESPERA_ANDEN' && (
        <p className="op-context">
          Espera una posición compatible. Puedes consultar su turno en la sección Colas.
          {enBahia(unidad.ubicacion) && ' Mientras espera, permanece en su bahía.'}
        </p>
      )}
      {unidad.estado === 'DESEMBARCANDO' && (
        <p className="op-context">
          {enBahia(unidad.ubicacion)
            ? 'Está desembarcando en bahía.'
            : 'Está desembarcando en el andén.'}{' '}
          Al finalizar, el motor decide el siguiente paso según los tiempos y la configuración de la
          sesión.
        </p>
      )}
      {unidad.estado === 'ABORDANDO_Y_DESEMBARCANDO' && (
        <p className="op-context">
          Atiende el abordaje y desembarque simultáneamente. Finaliza el intercambio antes de
          despachar.
        </p>
      )}
      {unidad.estado === 'ABORDANDO' && (
        <p className="op-context">Finaliza el abordaje cuando termine el servicio de pasajeros.</p>
      )}
      {unidad.estado === 'LISTO_PARA_DESPACHO' && (
        <p className="op-context">
          Servicio terminado. El despacho libera la posición para la siguiente unidad.
        </p>
      )}
      {unidad.estado === 'DESPACHADO' && (
        <p className="op-context">Recorrido cerrado. La unidad ya no ocupa una posición.</p>
      )}
      <div className="op-actions op-unit-actions" aria-busy={enviando}>
        {acciones.map((accion) => (
          <button
            type="button"
            key={accion}
            className="op-btn"
            disabled={!habilitado}
            onClick={() => ejecutar(accion)}
          >
            {enviando ? 'Enviando…' : ACCIONES[accion]}
          </button>
        ))}
        {!acciones.length && estado.estadoMotor === 'EJECUTANDO' && activa(unidad) && (
          <span className="op-muted">Sin acción manual disponible en este estado.</span>
        )}
      </div>
      {referencia && (
        <p className="op-reference">
          Lector de referencia actual: {referencia.idLector} · {referencia.idAnden}. La ubicación
          física se muestra arriba; esta referencia puede conservarse durante el descanso.
        </p>
      )}
    </article>
  );
}

function SesionEnfoque({ operacion }) {
  const { estado, catalogos, enviando, sincronizado, registrar } = operacion;
  const [seleccion, setSeleccion] = useState('');
  const [busqueda, setBusqueda] = useState('');
  const [filtro, setFiltro] = useState('activas');
  const unidades = unidadesDe(estado, catalogos);
  const activas = unidades.filter(activa);
  const q = busqueda.trim().toLocaleLowerCase('es');
  const coincide = (u) =>
    [u.id, u.nombre, u.placa, u.ramal, rutaLegible(u.ramal)].some((v) =>
      String(v || '')
        .toLocaleLowerCase('es')
        .includes(q),
    );
  const filtradas = unidades.filter(
    (u) =>
      coincide(u) &&
      (filtro === 'todas' ||
        (filtro === 'activas' && activa(u)) ||
        (filtro === 'listas' && u.estado === 'LISTO_PARA_DESPACHO') ||
        (filtro === 'bahia' && enBahia(u.ubicacion)) ||
        (filtro === 'cola' && u.estado === 'EN_ESPERA_ANDEN')),
  );
  // Selección estable durante el polling; un filtro nuevo limpia la selección.
  // Al despachar, la ficha permanece para confirmar el resultado, aunque salga de la lista activa.
  const seleccionada = unidades.find((u) => u.id === seleccion) || filtradas[0] || null;
  const idSeleccionado = seleccionada?.id;
  const habilitado =
    sincronizado && !enviando && !estado.requiereReinicio && estado.estadoMotor === 'EJECUTANDO';
  const ubicaciones = new Map(
    catalogos.andenes.map((a) => [a.idAnden, activas.filter((u) => u.ubicacion === a.idAnden)]),
  );
  const ocupados = [...ubicaciones.values()].filter((lista) => lista.length).length;
  const colas = Object.entries(estado.colas).filter(([, ids]) => ids.length);
  const bahias = activas.filter((u) => enBahia(u.ubicacion));
  function elegir(id) {
    setSeleccion(id);
    requestAnimationFrame(() => {
      const ficha = document.getElementById('op-unidad-titulo');
      ficha?.focus({ preventScroll: true });
      if (window.matchMedia('(max-width: 760px)').matches)
        ficha?.scrollIntoView({ block: 'start', behavior: 'instant' });
    });
  }
  function filtrar(valor) {
    setFiltro(valor);
    setSeleccion('');
  }
  return (
    <>
      <div className="op-summary" aria-label="Resumen de la sesión">
        <div>
          <strong>
            {ocupados}
            <small> / {catalogos.andenes.length}</small>
          </strong>
          <span>Andenes ocupados</span>
        </div>
        <div>
          <strong>{bahias.length}</strong>
          <span>Unidades en bahía</span>
        </div>
        <div>
          <strong>{colas.reduce((n, [, ids]) => n + ids.length, 0)}</strong>
          <span>Unidades en cola</span>
        </div>
        <div>
          <strong>{activas.filter((u) => u.estado === 'LISTO_PARA_DESPACHO').length}</strong>
          <span>Listas para despacho</span>
        </div>
      </div>
      <LlegadaSimulada
        estado={estado}
        catalogos={catalogos}
        unidades={unidades}
        habilitado={habilitado}
        enviando={enviando}
        registrar={registrar}
        onSeleccionar={elegir}
      />
      <div className="op-focus-layout">
        <section aria-labelledby="op-lista-titulo" className="op-list-column">
          <div className="op-section-head">
            <h3 id="op-lista-titulo">Unidades</h3>
            <span className="op-muted">{filtradas.length}</span>
          </div>
          <label className="op-field">
            Buscar unidad
            <input
              type="search"
              placeholder="Bus, placa o ruta"
              value={busqueda}
              onChange={(e) => {
                setBusqueda(e.target.value);
                setSeleccion('');
              }}
            />
          </label>
          <label className="op-field">
            Mostrar
            <select value={filtro} onChange={(e) => filtrar(e.target.value)}>
              <option value="activas">Unidades activas</option>
              <option value="listas">Listas para despacho</option>
              <option value="bahia">En bahía</option>
              <option value="cola">En cola</option>
              <option value="todas">Todas, incluidas despachadas</option>
            </select>
          </label>
          <div className="op-unit-list" role="group" aria-label="Seleccionar un autobús">
            {filtradas.map((u) => (
              <button
                key={u.id}
                type="button"
                className="op-select-unit"
                aria-pressed={u.id === idSeleccionado}
                onClick={() => elegir(u.id)}
              >
                <span className="op-list-unit-head">
                  <strong>Bus {u.id}</strong>
                  <span className="op-route">{rutaLegible(u.ramal)}</span>
                </span>
                <span className="op-list-place">
                  {ubicacionLegible(u.ubicacion, catalogos.andenes)}
                </span>
                <EstadoUnidad unidad={u} />
              </button>
            ))}
            {!filtradas.length && (
              <p className="op-empty">
                {unidades.length
                  ? 'No hay unidades que coincidan con el filtro.'
                  : 'Registra una llegada para comenzar.'}
              </p>
            )}
          </div>
        </section>
        <div className="op-detail-column">
          {seleccionada ? (
            <DetalleUnidad
              unidad={seleccionada}
              estado={estado}
              catalogos={catalogos}
              habilitado={habilitado}
              enviando={enviando}
              registrar={registrar}
            />
          ) : (
            <section className="op-detail op-empty-detail">
              <h3>La operación comienza con una llegada</h3>
              <p>
                Selecciona una unidad de la lista o registra su entrada. Aquí verás su ubicación y
                sus acciones.
              </p>
            </section>
          )}
          <div className="op-secondary-grid">
            <section className="op-panel" aria-labelledby="op-bahias-titulo">
              <div className="op-section-head">
                <h3 id="op-bahias-titulo">Bahías</h3>
                <small>Fuera de los andenes</small>
              </div>
              <ul className="op-place-list">
                {bahias.map((u) => (
                  <li key={u.id}>
                    <button
                      type="button"
                      onClick={() => elegir(u.id)}
                      aria-label={`Ver bus ${u.id} en ${ubicacionLegible(u.ubicacion)}`}
                    >
                      <span>
                        <strong>
                          Bus {u.id} · {rutaLegible(u.ramal)}
                        </strong>
                        <small>{ubicacionLegible(u.ubicacion)}</small>
                      </span>
                      <EstadoUnidad unidad={u} />
                    </button>
                  </li>
                ))}
              </ul>
              {!bahias.length && <p className="op-empty">Sin unidades en bahía.</p>}
            </section>
            <section className="op-panel" aria-labelledby="op-colas-titulo">
              <div className="op-section-head">
                <h3 id="op-colas-titulo">Colas</h3>
                <small>Orden del motor</small>
              </div>
              {colas.map(([grupo, ids]) => (
                <div key={grupo} className="op-queue-group">
                  <h4>{GRUPOS[grupo] || grupo}</h4>
                  <ol className="op-queue">
                    {ids.map((id, index) => {
                      const u = unidades.find((unidad) => unidad.id === id);
                      return (
                        <li key={id}>
                          <span className="op-number">{index + 1}</span>
                          <button type="button" disabled={!u} onClick={() => elegir(id)}>
                            <strong>Bus {id}</strong>
                            {u && (
                              <small>
                                {rutaLegible(u.ramal)} ·{' '}
                                {ubicacionLegible(u.ubicacion, catalogos.andenes)}
                              </small>
                            )}
                          </button>
                        </li>
                      );
                    })}
                  </ol>
                </div>
              ))}
              {!colas.length && <p className="op-empty">Sin unidades esperando.</p>}
            </section>
          </div>
          <section className="op-panel" aria-labelledby="op-posiciones-titulo">
            <div className="op-section-head">
              <h3 id="op-posiciones-titulo">Andenes de servicio</h3>
              <small>Ocupación actual</small>
            </div>
            <div className="op-position-grid">
              {catalogos.andenes.map((a) => {
                const presentes = ubicaciones.get(a.idAnden) || [];
                return (
                  <div
                    key={a.idAnden}
                    className={`op-position ${presentes.length ? 'op-position-occupied' : ''}`}
                  >
                    <strong>{ubicacionLegible(a.idAnden, catalogos.andenes)}</strong>
                    <small>
                      Lector {a.idLector} · {presentes.length} / {a.capacidad ?? 1} unidades
                    </small>
                    {presentes.length ? (
                      presentes.map((u) => (
                        <button
                          className="op-position-bus"
                          key={u.id}
                          type="button"
                          onClick={() => elegir(u.id)}
                        >
                          Bus {u.id} · {rutaLegible(u.ramal)}
                        </button>
                      ))
                    ) : (
                      <span className="op-muted">Libre</span>
                    )}
                  </div>
                );
              })}
            </div>
            {!catalogos.andenes.length && (
              <p className="op-empty">No hay andenes activos en el catálogo.</p>
            )}
          </section>
        </div>
      </div>

      <details>
        <summary className="op-btn">Últimos 100 eventos de la sesión</summary>
        <Bitacora estado={estado} catalogos={catalogos} idSeleccionado={idSeleccionado} />
      </details>
      <p className="op-footnote">
        Una unidad puede permanecer en bahía y estar a la vez en la cola de asignación. Los conteos
        de bahías y colas describen aspectos distintos de la operación.
      </p>
    </>
  );
}

function VistaManual() {
  const operacion = useOperacionSimulada();
  const {
    estado,
    catalogos,
    actualizado,
    consultando,
    enviando,
    sincronizado,
    errorConexion,
    aviso,
    actualizar,
    comando,
  } = operacion;
  const [entradaPuntero, setEntradaPuntero] = useState(false);
  const puedeControlar = Boolean(estado && sincronizado && !enviando);
  const estadoTexto = { DETENIDO: 'Detenido', EJECUTANDO: 'En ejecución', PAUSADO: 'Pausado' };
  return (
    <div
      className="op-focus"
      data-pointer={entradaPuntero ? 'true' : 'false'}
      onPointerDown={() => setEntradaPuntero(true)}
      onKeyDown={() => setEntradaPuntero(false)}
    >
      <header className="op-page-heading">
        <div>
          <p className="op-eyebrow">Entorno de simulación · Enfoque</p>
          <h2>Una unidad. Todo su contexto.</h2>
          <p className="op-subtitle">
            Selecciona un autobús para ver dónde está y realizar su siguiente acción.
          </p>
        </div>
        <div className="op-clock">
          <strong>
            {estado ? minuto(estado.tiempoActual) : '—'}
            <small> min</small>
          </strong>
          <span
            className={`op-badge ${estado?.estadoMotor === 'EJECUTANDO' ? 'op-verde' : 'op-ambar'}`}
          >
            {estado ? estadoTexto[estado.estadoMotor] : 'Consultando estado'}
          </span>
        </div>
      </header>
      <div className="op-toolbar">
        <button
          className="op-btn op-primary"
          type="button"
          disabled={
            !puedeControlar || estado?.requiereReinicio || estado?.estadoMotor === 'EJECUTANDO'
          }
          onClick={() => comando('iniciar')}
        >
          {estado?.estadoMotor === 'PAUSADO' ? 'Continuar' : 'Iniciar'}
        </button>
        <button
          className="op-btn"
          type="button"
          disabled={
            !puedeControlar || estado?.requiereReinicio || estado?.estadoMotor !== 'EJECUTANDO'
          }
          onClick={() => comando('pausar')}
        >
          Pausar
        </button>
        <NuevaSesion
          deshabilitado={!puedeControlar}
          enviando={enviando}
          onConfirmar={() => comando('reiniciar')}
        />
        <span className="op-spacer" />
        <button
          className="op-btn op-quiet"
          type="button"
          disabled={enviando}
          onClick={() => actualizar(true)}
        >
          Actualizar datos
        </button>
      </div>
      <p className="op-sync">
        {enviando
          ? 'Enviando acción…'
          : !sincronizado
            ? 'Esperando confirmar el estado del servidor.'
            : 'Datos de la sesión simulada.'}{' '}
        {actualizado && `Última actualización: ${fechaHora(actualizado, true)}.`}{' '}
        {consultando && !enviando && <span>Consultando…</span>}
      </p>
      {errorConexion && (
        <p role="alert" className="op-notice op-error">
          {errorConexion} Los datos visibles pueden estar desactualizados. Las acciones se
          habilitarán al recuperar la conexión.
        </p>
      )}
      {aviso && (
        <p
          role={aviso.tipo === 'error' ? 'alert' : 'status'}
          className={`op-notice ${aviso.tipo === 'error' ? 'op-error' : 'op-success'}`}
        >
          {aviso.texto}
        </p>
      )}
      {estado?.requiereReinicio && (
        <p role="alert" className="op-notice">
          El motor solicita una nueva sesión para recuperar la operación.
        </p>
      )}
      {estado?.estadoMotor === 'PAUSADO' && (
        <p className="op-notice">
          Simulación pausada. Puedes consultar las unidades; pulsa Continuar para registrar eventos.
        </p>
      )}
      {estado?.estadoMotor === 'DETENIDO' && (
        <p className="op-notice">
          Sesión preparada. Pulsa Iniciar para registrar llegadas y operar unidades.
        </p>
      )}
      {estado && catalogos ? (
        <SesionEnfoque key={estado.sesionId} operacion={operacion} />
      ) : (
        <section className="op-detail op-empty-detail">
          <h3>{errorConexion ? 'No se pudo cargar la operación' : 'Cargando la sesión'}</h3>
          <p>
            {errorConexion
              ? 'Pulsa Actualizar datos para volver a consultar el backend.'
              : 'Se están consultando las unidades, los andenes y las acciones disponibles.'}
          </p>
        </section>
      )}
    </div>
  );
}

export function VistaSimulador({ casoInicial = null, modoInicial = 'manual' }) {
  const [modo, setModo] = useState(modoInicial);
  const [laboratorioAbierto, setLaboratorioAbierto] = useState(modoInicial === 'escenarios');
  const [entrada, setEntrada] = useState({ casoInicial, modoInicial });
  if (entrada.casoInicial !== casoInicial || entrada.modoInicial !== modoInicial) {
    setEntrada({ casoInicial, modoInicial });
    setModo(modoInicial);
    setLaboratorioAbierto(modoInicial === 'escenarios');
  }
  return (
    <div>
      <nav className="sim-modes" aria-label="Modo de simulación">
        <button type="button" aria-pressed={modo === 'manual'} onClick={() => setModo('manual')}>
          Operación manual
        </button>
        <button
          type="button"
          aria-pressed={modo === 'escenarios'}
          onClick={() => {
            setLaboratorioAbierto(true);
            setModo('escenarios');
          }}
        >
          Escenarios · ¿qué pasaría si?
        </button>
      </nav>
      {modo === 'escenarios' && (
        <p className="lab-notice">
          Cambiar de modo no pausa la sesión manual. Si su reloj está iniciado, continuará
          avanzando. Puedes pausarlo desde Operación manual.
        </p>
      )}
      <div hidden={modo !== 'manual'}>
        <VistaManual />
      </div>
      {laboratorioAbierto && (
        <div hidden={modo !== 'escenarios'}>
          <LaboratorioEscenarios casoInicial={casoInicial} />
        </div>
      )}
    </div>
  );
}
