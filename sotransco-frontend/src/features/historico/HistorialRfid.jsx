import { Estados53C } from './ReproduccionJornada.jsx';
import { useDataSource } from '../../hooks/useDataSource.js';
import { fechaHora } from '../../utils/formatoRegional.js';
import { useEffect, useState } from 'react';
import { apiJSON } from '../../api/http.js';

const numero = (valor) =>
  valor !== null && valor !== undefined && valor !== '' && Number.isFinite(Number(valor))
    ? Number(valor).toLocaleString(undefined, { maximumFractionDigits: 3 })
    : 'Sin dato';

function lecturaClave(lectura) {
  return lectura.orden || lectura.idRegistro || `${lectura.uidTag}-${lectura.timestamp}`;
}

function adaptarLectura(lectura) {
  return {
    ...lectura,
    tipo: lectura.tipo || lectura.eventoLogico,
    uid: lectura.codigo_bus_snapshot || lectura.uid_tag || lectura.uidTag,
    punto:
      lectura.codigo_anden_snapshot ||
      (lectura.id_lector ? `Lector ${lectura.id_lector}` : 'Sin posición'),
    instante: lectura.instante_ms || lectura.timestamp,
    aplicada: lectura.aplicada ?? true,
  };
}

export function HistorialRfid() {
  const { entorno, canal } = useDataSource();
  return <HistorialRfidCanal key={`${entorno}:${canal}`} entorno={entorno} canal={canal} />;
}

function HistorialRfidCanal({ entorno, canal }) {
  const [cursores, setCursores] = useState([null]);
  const [pagina, setPagina] = useState(null);
  const [panel, setPanel] = useState(null);
  const [error, setError] = useState('');
  const [cargando, setCargando] = useState(false);
  const [revision, setRevision] = useState(0);
  const cursor = cursores.at(-1);
  const [ahora, setAhora] = useState(Date.now);
  useEffect(() => {
    const id = setInterval(() => setAhora(Date.now()), 1000);
    return () => clearInterval(id);
  }, []);

  useEffect(() => {
    let vigente = true,
      timer;
    async function cargar(inicial = false) {
      if (inicial) setCargando(true);
      try {
        const panelRuta =
          entorno === 'PRUEBA'
            ? `/api/observaciones/pruebas/panel?canal=${encodeURIComponent(canal)}`
            : '/api/telemetria/estado';
        const lecturaRuta =
          entorno === 'PRUEBA'
            ? `/api/observaciones/pruebas?canal=${encodeURIComponent(canal)}`
            : `/api/observaciones/real/pagina?limite=50${cursor ? `&antes=${cursor}` : ''}`;
        const [panelActual, lecturas] = await Promise.all([
          apiJSON(panelRuta),
          lecturaRuta ? apiJSON(lecturaRuta) : Promise.resolve(null),
        ]);
        if (vigente) {
          setPanel(panelActual);
          setPagina(lecturas);
          setError('');
        }
      } catch (e) {
        if (vigente) setError(e.message);
      } finally {
        if (vigente) {
          setCargando(false);
          timer = setTimeout(() => cargar(), 1000);
        }
      }
    }
    cargar(true);
    return () => {
      vigente = false;
      clearTimeout(timer);
    };
  }, [entorno, canal, cursor, revision]);

  const lecturas =
    entorno === 'PRUEBA'
      ? (panel?.ultimasLecturas || []).map(adaptarLectura)
      : (pagina?.items || []).map(adaptarLectura);
  const estados = panel?.ocupacionAndenes || [];
  const intercambio = panel?.intercambioExterior;

  return (
    <section className="bg-card border border-border rounded-xl p-4 md:p-6 space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h2 className="text-lg font-semibold">Historial RFID</h2>
          <p className="text-sm text-muted">
            Lecturas, estados e indicadores del entorno seleccionado.
          </p>
        </div>
        <button
          className="telemetry-button"
          disabled={cargando}
          onClick={() => {
            setCursores([null]);
            setRevision((v) => v + 1);
          }}
        >
          Actualizar
        </button>
      </div>
      <div className="flex flex-wrap items-end gap-3">
        <label className="text-sm text-muted flex flex-col gap-1">
          Entorno
          <select
            value={entorno}
            disabled
            className="min-h-10 rounded border border-border bg-card px-2 text-main"
          >
            <option value="REAL">Real</option>
            <option value="PRUEBA">Pruebas</option>
          </select>
        </label>
        <div className="text-sm text-muted">
          <span className="block">Canal</span>
          <strong className="text-main">{canal}</strong>
        </div>
        <span className="rounded-full border border-border px-3 py-1 text-sm text-muted">
          {entorno === 'PRUEBA' ? 'Entorno de pruebas' : 'Entorno real'}
        </span>
      </div>
      {entorno === 'PRUEBA' && (
        <>
          <p className="text-sm text-muted">
            Seguimiento del canal cada segundo. Para una reproducción nueva usa un canal exclusivo y
            --live --speed 1. Los tiempos mostrados desde el último evento no prueban nuevas
            llegadas.
          </p>
          <Estados53C
            ahora={ahora}
            seguimiento
            eventos={(Array.isArray(pagina) ? pagina : []).filter(
              (e) => e.aplicada && e.ramal_snapshot === 'RUTA_53C',
            )}
          />
        </>
      )}
      {error && (
        <p role="alert" className="text-negative">
          {error}
        </p>
      )}
      {cargando && !panel && (
        <p role="status">Consultando panel {entorno === 'PRUEBA' ? 'de pruebas' : 'real'}…</p>
      )}
      {panel && (
        <>
          {entorno === 'PRUEBA' && (
            <section
              className="rounded-lg border border-border p-4 space-y-2"
              aria-label="Indicador de intercambio exterior"
            >
              <h3 className="font-semibold">Intercambio exterior</h3>
              <p className="text-2xl font-semibold">
                {numero(intercambio?.muestras)}{' '}
                <span className="text-base font-normal text-muted">muestras completas</span>
              </p>
              <p className="text-sm text-muted">
                Media conjunta:{' '}
                <strong className="text-main">
                  {intercambio?.mediaSegundos !== null &&
                  intercambio?.mediaSegundos !== undefined &&
                  Number.isFinite(Number(intercambio.mediaSegundos))
                    ? `${numero(intercambio.mediaSegundos)} s`
                    : 'Sin muestra'}
                </strong>
              </p>
            </section>
          )}
          <section aria-label="Estados observados">
            <h3 className="font-semibold mb-2">Estados y posiciones</h3>
            {!estados.length ? (
              <p className="text-muted">No hay estados de posición para este entorno.</p>
            ) : (
              <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
                {estados.map((estado) => (
                  <article key={estado.idAnden} className="rounded-lg border border-border p-3">
                    <strong>{estado.idAnden}</strong>
                    <p className="text-sm text-muted">
                      {numero(estado.ocupacion)} unidad(es) ·{' '}
                      {estado.observado ? 'Observado' : 'Sin lectura reciente'}
                    </p>
                    {estado.autobuses?.map((bus) => (
                      <p key={bus.id} className="text-sm">
                        {bus.id} · {bus.ramal}
                      </p>
                    ))}
                  </article>
                ))}
              </div>
            )}
          </section>
          <details aria-label="Lecturas RFID">
            <summary className="font-semibold cursor-pointer">
              Ver detalle de lecturas ({lecturas.length})
            </summary>
            {!lecturas.length ? (
              <p className="text-muted">No hay lecturas para este entorno y canal.</p>
            ) : (
              <ol className="divide-y divide-border">
                {lecturas.map((l) => (
                  <li
                    key={lecturaClave(l)}
                    className="py-4 flex flex-col gap-2 sm:flex-row sm:justify-between"
                  >
                    <div className="min-w-0 break-words">
                      <strong>
                        {l.tipo} · {l.uid}
                      </strong>
                      <p className="text-sm text-muted">
                        {l.punto} · {l.aplicada ? 'Aplicada al estado' : 'Conservada sin aplicar'}
                      </p>
                      {l.anomalia && (
                        <p className="text-warning text-sm break-words">{l.anomalia}</p>
                      )}
                    </div>
                    <time
                      dateTime={new Date(l.instante).toISOString()}
                      className="text-sm text-muted shrink-0"
                    >
                      {fechaHora(l.instante)}
                    </time>
                  </li>
                ))}
              </ol>
            )}
          </details>
        </>
      )}
      {entorno === 'REAL' && (
        <nav
          className="flex flex-wrap items-center justify-between gap-3"
          aria-label="Páginas del historial real"
        >
          <button
            className="telemetry-button"
            disabled={cargando || cursores.length === 1}
            onClick={() => setCursores((c) => c.slice(0, -1))}
          >
            Anterior
          </button>
          <span className="text-sm">Página {cursores.length}</span>
          <button
            className="telemetry-button"
            disabled={cargando || Boolean(error) || !pagina?.hayMas}
            onClick={() => setCursores((c) => [...c, pagina.antes])}
          >
            Más antiguas
          </button>
        </nav>
      )}
    </section>
  );
}
