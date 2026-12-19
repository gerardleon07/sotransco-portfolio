import { EvaluacionBloqueo53C, MetasBloqueo53C } from './EvaluacionBloqueo53C.jsx';
import { ReproduccionJornada } from '../historico/ReproduccionJornada.jsx';
import { useEffect, useRef, useState } from 'react';
import {
  ArrowLeft,
  ArrowRight,
  BookOpen,
  Check,
  Download,
  FlaskConical,
  History,
  ShieldCheck,
} from 'lucide-react';
import { laboratorioService } from './laboratorioService.js';
import { useDataSource } from '../../hooks/useDataSource.js';
import { fechaHora } from '../../utils/formatoRegional.js';
import '../../styles/features/laboratorio-jornadas.css';
const fmt = (v) =>
  Number.isFinite(v) ? v.toLocaleString('es-SV', { maximumFractionDigits: 3 }) : 'Sin muestra';
const ruta = (v) => String(v || 'Sin ruta').replace('RUTA_53', '53-');
const etiquetas = {
  COMPLETADO: 'Análisis completado',
  EVIDENCIA_INSUFICIENTE: 'Evidencia insuficiente',
  FALLIDO: 'Fallido',
};
function exportar(datos) {
  const url = URL.createObjectURL(
    new Blob([JSON.stringify(datos, null, 2)], { type: 'application/json' }),
  );
  const link = document.createElement('a');
  link.href = url;
  link.download = `laboratorio-${datos.id}.json`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
function Resumen({ caso }) {
  const s = caso.snapshot;
  return (
    <div className="lj-origin">
      <ShieldCheck size={19} />
      <div>
        <strong>
          {s.fecha} · {s.entorno} · {s.canal}
        </strong>
        <p>
          {s.lecturas.length} lecturas del día · {caso.recorridos.length} recorridos ·{' '}
          {s.contextoPrevio.length} lecturas de contexto previo
        </p>
        <p>
          Capturado por {caso.usuario} · {fechaHora(caso.creadoMs)} · Día completo, hora de El
          Salvador
        </p>
      </div>
    </div>
  );
}
function TablaLecturas({ lecturas }) {
  const [pagina, setPagina] = useState(0);
  return (
    <>
      <div className="lj-table">
        <table>
          <caption>Lecturas originales · {lecturas.length} registros</caption>
          <thead>
            <tr>
              <th>ID / recorrido</th>
              <th>Hora</th>
              <th>Ruta / autobús</th>
              <th>Evento / lector</th>
              <th>Calidad</th>
            </tr>
          </thead>
          <tbody>
            {lecturas.slice(pagina * 50, pagina * 50 + 50).map((e) => (
              <tr key={e.orden}>
                <td>
                  #{e.orden}
                  <small>{e.recorrido_id || 'Sin recorrido'}</small>
                </td>
                <td>{fechaHora(e.instante_ms)}</td>
                <td>
                  {ruta(e.ramal_snapshot)}
                  <small>{e.codigo_bus_snapshot || e.uid_tag}</small>
                </td>
                <td>
                  {e.tipo}
                  <small>
                    {e.codigo_anden_snapshot || `Lector ${e.id_lector}`} {e.fase || ''}
                  </small>
                </td>
                <td>
                  {e.aplicada ? 'Aplicada' : 'Sin aplicar'}
                  <small>{e.anomalia || 'Sin anomalía registrada'}</small>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {lecturas.length > 50 && (
        <nav className="lj-actions" aria-label="Páginas de evidencia">
          <button disabled={!pagina} onClick={() => setPagina((p) => p - 1)}>
            Anterior
          </button>
          <span>
            Página {pagina + 1} / {Math.ceil(lecturas.length / 50)}
          </span>
          <button
            disabled={(pagina + 1) * 50 >= lecturas.length}
            onClick={() => setPagina((p) => p + 1)}
          >
            Siguiente
          </button>
        </nav>
      )}
    </>
  );
}
function Evidencia({ caso }) {
  const [recorrido, setRecorrido] = useState('');
  const lecturas = [...caso.snapshot.contextoPrevio, ...caso.snapshot.lecturas];
  const elegidas = recorrido
    ? lecturas.filter((e) => `${e.uid_tag}|${e.recorrido_id}` === recorrido)
    : caso.snapshot.lecturas;
  return (
    <details className="lj-panel">
      <summary>Auditar recorridos y lecturas de origen</summary>
      <div className="lj-stack">
        <label>
          Recorrido
          <select
            aria-label="Recorrido"
            value={recorrido}
            onChange={(e) => setRecorrido(e.target.value)}
          >
            <option value="">Todas las lecturas del día</option>
            {caso.recorridos.map((r) => (
              <option key={`${r.bus}|${r.id}`} value={`${r.bus}|${r.id}`}>
                {r.id} · {ruta(r.ramal)} · {r.bus} ·{' '}
                {r.completo ? 'Con intervalo completo' : 'Incompleto'}
              </option>
            ))}
          </select>
        </label>
        <TablaLecturas key={recorrido} lecturas={elegidas} />
        <details>
          <summary>Identidad e integridad del caso</summary>
          <p className="lj-mono">
            ID: {caso.id}
            <br />
            SHA-256: {caso.huella}
          </p>
          <p>
            Huella verificada al recuperar la copia. Las lecturas operativas no se editan desde este
            laboratorio. La huella detecta cambios; no es una firma externa.
          </p>
        </details>
      </div>
    </details>
  );
}
function Estadistica({ titulo, valor, unidad = 'min' }) {
  return (
    <article className="lj-stat">
      <span>{titulo}</span>
      <strong>
        {fmt(valor?.media)}
        {Number.isFinite(valor?.media) && <small> {unidad}</small>}
      </strong>
      <p>
        n={valor?.muestras ?? 0} · σ={fmt(valor?.desviacion)} · máx. {fmt(valor?.maximo)}
      </p>
    </article>
  );
}
function Bases() {
  return (
    <div className="lj-stack">
      <div className="lj-note">
        <BookOpen size={20} />
        <p>
          Criterios de la especificación aprobada. Falta contrastarlos con las versiones vigentes de
          los capítulos II y III. Para 53C se aplican las metas experimentales de bloqueo acordadas;
          no son umbrales universales de servicio ni de congestión.
        </p>
      </div>
      <div className="lj-table">
        <table>
          <caption>Criterios y fórmulas</caption>
          <thead>
            <tr>
              <th>Indicador</th>
              <th>Base de cálculo</th>
              <th>Interpretación</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>Espera de autobús</td>
              <td>W = inicio − llegada al recurso</td>
              <td>Solo con llegada explícita. Reducir frente a la base, manteniendo atención.</td>
            </tr>
            <tr>
              <td>Servicio / tiempo en el punto</td>
              <td>S = fin − inicio · T = W + S</td>
              <td>No recortar duraciones sin una medida operativa justificada.</td>
            </tr>
            <tr>
              <td>Permanencia / retraso</td>
              <td>Salida − entrada · máx(0, salida − programada)</td>
              <td>Sin entrada/salida no hay permanencia. Sin horario no se evalúa retraso.</td>
            </tr>
            <tr>
              <td>Regularidad</td>
              <td>h entre eventos equivalentes · CV = s / media(h)</td>
              <td>
                Por ruta y sentido. Sin categorías normativas; media positiva y muestra suficiente.
              </td>
            </tr>
            <tr>
              <td>Utilización / cola</td>
              <td>Ocupación / disponibilidad · ∫Q(t)dt / T</td>
              <td>
                Cada unidad de recurso por separado. Incluye espera pendiente dentro del horizonte.
              </td>
            </tr>
            <tr>
              <td>Fallo de parada</td>
              <td>100 × llegadas sin posición compatible libre / llegadas</td>
              <td>Referencia de diseño TCQSM; requiere perfil y contexto justificados.</td>
            </tr>
          </tbody>
        </table>
      </div>
      <p className="lj-muted">
        <a
          href="https://onlinepubs.trb.org/onlinepubs/tcrp/docs/tcrp100/Part4.pdf"
          target="_blank"
          rel="noreferrer"
        >
          TCQSM, segunda edición, parte 4, p. 4-9
        </a>
        : fuera del centro, objetivo 2,5 % y admisión hasta 7,5 %; centro urbano, referencia 7,5–15
        %. No son límites legales salvadoreños ni una escala universal de calidad.
      </p>
    </div>
  );
}
function GraficaEspera({ escenarios }) {
  const max = Math.max(1, ...escenarios.map((e) => e.esperaTotal));
  return (
    <figure className="lj-panel">
      <figcaption>Espera acumulada de autobuses dentro del mismo horizonte</figcaption>
      <p className="lj-muted">Minutos · todas las rutas competidoras · calculado por el modelo</p>
      <svg
        viewBox="0 0 680 170"
        role="img"
        aria-label={escenarios.map((e) => `${e.nombre}: ${fmt(e.esperaTotal)} minutos`).join('. ')}
      >
        {escenarios.map((e, i) => (
          <g key={e.nombre}>
            <text x="0" y={30 + i * 52} className="lj-svg-label">
              {i === 0 ? 'Base modelada' : i === 1 ? 'Mayor exigencia' : 'Con medida'}
            </text>
            <rect
              x="160"
              y={12 + i * 52}
              width={(e.esperaTotal / max) * 410}
              height="24"
              rx="4"
              className={i === 2 ? 'lj-bar-measure' : 'lj-bar'}
            />
            <text x="590" y={30 + i * 52} className="lj-svg-label">
              {fmt(e.esperaTotal)}
            </text>
          </g>
        ))}
      </svg>
    </figure>
  );
}
function GraficaDuraciones({ visitas }) {
  const vs = visitas.filter((v) => Number.isFinite(v.fin) && v.fin > v.inicio);
  const max = Math.max(1, ...vs.map((v) => v.fin - v.inicio));
  return (
    <figure className="lj-panel">
      <figcaption>Duración de visitas a lo largo del día · rutas seleccionadas</figcaption>
      <p className="lj-muted">
        Cada punto es un intervalo observado completo, no una espera inferida. Eje vertical:
        minutos. Eje horizontal: hora local de inicio.
      </p>
      <svg
        viewBox="0 0 720 220"
        role="img"
        aria-label={`${vs.length} visitas completas, duración máxima ${fmt(max)} minutos`}
      >
        {[0, 0.5, 1].map((f) => (
          <g key={f}>
            <line
              x1="45"
              y1={180 - f * 150}
              x2="690"
              y2={180 - f * 150}
              stroke="currentColor"
              opacity=".12"
            />
            <text x="2" y={184 - f * 150} className="lj-svg-label">
              {fmt(max * f)}
            </text>
          </g>
        ))}
        {[0, 6, 12, 18, 24].map((h) => (
          <text key={h} x={45 + (h / 24) * 630} y="210" className="lj-svg-label">
            {String(h).padStart(2, '0')}:00
          </text>
        ))}
        {vs.map((v) => (
          <circle
            key={v.id}
            cx={45 + (Math.max(0, v.inicio) / 1440) * 630}
            cy={180 - ((v.fin - v.inicio) / max) * 150}
            r="4"
            className="lj-bar-measure"
          >
            <title>
              {v.recorrido} · {ruta(v.ramal)} · {fmt(v.fin - v.inicio)} min
            </title>
          </circle>
        ))}
      </svg>
      {!vs.length && <p>Sin intervalos completos para graficar.</p>}
    </figure>
  );
}
function Resultado({ ejecucion, onVolver, onResultado, onAbrirOrigen }) {
  const [tab, setTab] = useState('resultado');
  const [mostrarPropuesta, setMostrarPropuesta] = useState(false);
  const d = ejecucion.documento,
    r = d.resultado,
    caso = ejecucion.caso;
  if (mostrarPropuesta)
    return (
      <Propuesta
        ejecucion={ejecucion}
        onVolver={() => setMostrarPropuesta(false)}
        onResultado={onResultado}
      />
    );
  if (ejecucion.estado === 'FALLIDO')
    return (
      <section className="lj-panel lj-stack">
        <h1>Análisis fallido</h1>
        <p role="alert">{r.error}</p>
        <p>ID: {ejecucion.id}</p>
        <button onClick={() => exportar(ejecucion)}>Exportar evidencia</button>
        <button onClick={onVolver}>Volver al historial</button>
      </section>
    );
  return (
    <div className="lj-stack">
      <div className="lj-actions">
        <button onClick={onVolver}>
          <ArrowLeft size={16} /> Análisis anteriores
        </button>
        <button onClick={() => exportar(ejecucion)}>
          <Download size={16} /> Exportar evidencia completa
        </button>
      </div>
      <header>
        <p className="lj-eyebrow">
          {d.tipo === 'ANALISIS_DIA' ? 'Análisis del día' : 'Evaluación de propuesta'} ·{' '}
          {etiquetas[ejecucion.estado]}
        </p>
        <h1>Análisis del {caso.snapshot.fecha}</h1>
        <p className="lj-muted">
          {d.rutas.map(ruta).join(', ')} · {fechaHora(d.creadoEn)} · {d.usuario} · Método{' '}
          {d.versionMetodo}
        </p>
      </header>
      <Resumen caso={caso} />
      <nav className="lj-tabs" aria-label="Secciones del resultado">
        {[
          [
            'resultado',
            d.tipo === 'ANALISIS_DIA' ? 'Diagnóstico del día' : 'Resultado de propuesta',
          ],
          ['datos', 'Datos y trazabilidad'],
          ['metodo', 'Método y condiciones'],
        ].map(([id, label]) => (
          <button key={id} aria-pressed={tab === id} onClick={() => setTab(id)}>
            {label}
          </button>
        ))}
      </nav>
      {tab === 'resultado' && (
        <>
          {d.tipo === 'ANALISIS_DIA' && (
            <section className="lj-note">
              <FlaskConical size={20} />
              <div>
                <p>
                  Este análisis usa únicamente los registros del día. Si quieres ensayar cambios,
                  puedes hacerlo después sin modificar este diagnóstico.
                </p>
                <button className="lj-primary" onClick={() => setMostrarPropuesta(true)}>
                  Evaluar propuesta de mejora
                </button>
              </div>
            </section>
          )}
          {d.analisisOrigenId && (
            <p className="lj-muted">
              Propuesta vinculada a un diagnóstico guardado.{' '}
              <button onClick={() => onAbrirOrigen(d.analisisOrigenId)}>
                Ver análisis de origen
              </button>
            </p>
          )}
          <section className="lj-panel lj-conclusion">
            <p className="lj-eyebrow">Conclusión</p>
            <h2>{r.conclusion}</h2>
            <p>{r.propuesta}</p>
          </section>
          <EvaluacionBloqueo53C datos={r.bloqueo53C} />
          {r.diagnostico && (
            <div className="lj-table">
              <table>
                <caption>Evaluación con criterios predeterminados · rutas seleccionadas</caption>
                <thead>
                  <tr>
                    <th>Indicador</th>
                    <th>Resultado</th>
                    <th>Muestras</th>
                    <th>Interpretación</th>
                  </tr>
                </thead>
                <tbody>
                  {r.diagnostico.map((x) => (
                    <tr key={x.indicador}>
                      <td>{x.indicador}</td>
                      <td>{x.estado === 'DESCRIPTIVO' ? 'Hallazgo observado' : 'No evaluable'}</td>
                      <td>{x.muestras}</td>
                      <td>{x.detalle}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
          <h2>Lo observado en el día completo</h2>
          <div className="lj-stats">
            <Estadistica titulo="Espera explícita por recurso" valor={r.observado.esperaRecurso} />
            <Estadistica titulo="Permanencia en posición" valor={r.observado.ocupacionPosicion} />
            <Estadistica titulo="Intercambio exterior" valor={r.observado.intercambioExterior} />
            <Estadistica titulo="Permanencia en terminal" valor={r.observado.permanenciaTerminal} />
          </div>
          <p className="lj-muted">
            {r.observado.lecturas} lecturas · {r.observado.sinAplicar} sin aplicar ·{' '}
            {r.observado.intervalosIncompletos} intervalos incompletos. Los promedios usan muestras
            completas; una visita exterior no representa un viaje completo de terminal.
          </p>
          <div className="lj-table">
            <table>
              <caption>Rutas seleccionadas · tiempos observados en minutos</caption>
              <thead>
                <tr>
                  <th>Ruta</th>
                  <th>Visitas</th>
                  <th>Duración media / muestras</th>
                  <th>Espera media / muestras</th>
                </tr>
              </thead>
              <tbody>
                {r.porRuta.map((f) => (
                  <tr key={f.ramal}>
                    <td>{ruta(f.ramal)}</td>
                    <td>{f.visitas}</td>
                    <td>
                      {fmt(f.duracion.media)} / {f.duracion.muestras}
                    </td>
                    <td>
                      {fmt(f.espera.media)} / {f.espera.muestras}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {r.intervalos53C && (
            <section className="lj-panel lj-stack">
              <h2>
                Continuidad de 53C · indicador secundario menor de {r.intervalos53C.umbralMinutos}{' '}
                minutos
              </h2>
              <p>
                {r.intervalos53C.criterio} {r.intervalos53C.definicion}
              </p>
              <p role="status">
                {r.intervalos53C.cruces} intervalos alcanzan o superan el umbral. Podrían afectar el
                rendimiento de la ruta; requieren revisión.
              </p>
              <div className="lj-table">
                <table>
                  <thead>
                    <tr>
                      <th>Sentido / lector</th>
                      <th>Entre recorridos</th>
                      <th>Minutos</th>
                      <th>Evaluación</th>
                    </tr>
                  </thead>
                  <tbody>
                    {r.intervalos53C.intervalos.map((x) => (
                      <tr key={`${x.lector}-${x.siguiente}`}>
                        <td>
                          {x.sentido} · {x.lector}
                        </td>
                        <td>
                          {x.anterior} → {x.siguiente}
                        </td>
                        <td>{fmt(x.minutos)}</td>
                        <td>
                          {
                            {
                              UMBRAL_CRUZADO: 'Umbral alcanzado o superado',
                              DENTRO_OBJETIVO: 'Dentro del objetivo',
                              SOLAPAMIENTO: 'Visitas solapadas; revisar',
                              NO_EVALUABLE: 'Sin cierre suficiente',
                            }[x.estado]
                          }
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          )}
          <ReproduccionJornada caso={caso} umbral={d.umbralIntervaloMinutos ?? 5} />
          <GraficaDuraciones visitas={r.visitas} />
          {!!r.bloqueosModelo.length && (
            <section className="lj-panel">
              <h2>Comparación no evaluable</h2>
              <ul>
                {r.bloqueosModelo.map((x) => (
                  <li key={x}>{x}</li>
                ))}
              </ul>
            </section>
          )}
          {!!r.escenarios.length && (
            <>
              <div className="lj-note">
                <FlaskConical size={20} />
                <p>
                  Los siguientes resultados son estimaciones deterministas. La base modelada no
                  reemplaza lo observado. Exigencia y medida conservan llegadas, servicios y
                  horizonte equivalentes; solo cambia la capacidad declarada.
                </p>
              </div>
              <GraficaEspera escenarios={r.escenarios} />
              <div className="lj-table">
                <table>
                  <caption>Comparación de escenarios · horizonte {r.horizonte} min</caption>
                  <thead>
                    <tr>
                      <th>Escenario</th>
                      <th>Atendidos / pendientes</th>
                      <th>Espera media de completados</th>
                      <th>Cola media temporal</th>
                      <th>Fallo de parada</th>
                    </tr>
                  </thead>
                  <tbody>
                    {r.escenarios.map((e) => (
                      <tr key={e.nombre}>
                        <td>{e.nombre}</td>
                        <td>
                          {e.completados} / {e.pendientes}
                        </td>
                        <td>
                          {fmt(e.espera.media)} min
                          <small>
                            n={e.espera.muestras}; σ={fmt(e.espera.desviacion)}
                          </small>
                        </td>
                        <td>{fmt(e.colaMediaTemporal)}</td>
                        <td>
                          {fmt(e.falloParadaPorcentaje)} %<small>{e.falloReferencia}</small>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <div className="lj-table">
                <table>
                  <caption>Efectos por ruta: medida frente a mayor exigencia</caption>
                  <thead>
                    <tr>
                      <th>Ruta afectada</th>
                      <th>Espera exigencia → medida</th>
                      <th>Mejora relativa</th>
                      <th>Atendidos exigencia → medida</th>
                    </tr>
                  </thead>
                  <tbody>
                    {r.cambiosPorRuta?.map((x) => (
                      <tr key={x.ramal}>
                        <td>{ruta(x.ramal)}</td>
                        <td>
                          {fmt(x.esperaExigencia)} → {fmt(x.esperaMedida)} min
                        </td>
                        <td>
                          {fmt(x.mejoraPorcentaje)}
                          {Number.isFinite(x.mejoraPorcentaje) ? ' %' : ''}
                        </td>
                        <td>
                          {x.completadosExigencia} → {x.completadosMedida}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <section className="lj-panel">
                <h2>Utilización por unidad de recurso · escenario con medida</h2>
                {r.escenarios.at(-1).ocupacion.map((p) => (
                  <div className="lj-util" key={`${p.posicion}-${p.unidad}`}>
                    <span>
                      {p.posicion} · unidad {p.unidad}
                    </span>
                    <meter
                      min="0"
                      max="100"
                      value={p.utilizacionPorcentaje}
                      aria-label={`${p.posicion} unidad ${p.unidad}`}
                    />
                    <strong>{fmt(p.utilizacionPorcentaje)} %</strong>
                  </div>
                ))}
              </section>
            </>
          )}
          <details className="lj-panel">
            <summary>Regularidad entre inicios observados por ruta y sentido</summary>
            {!r.regularidad.length && (
              <p>Sin sentido IDA/REGRESO identificado; no se agrupan intervalos por sentido.</p>
            )}
            {r.regularidad.map((x) => (
              <p key={x.rutaSentido}>
                {x.rutaSentido}: media {fmt(x.intervalos.media)} min · CV {fmt(x.cv)} · n=
                {x.intervalos.muestras}. {x.referencia}
              </p>
            ))}
          </details>
          <section className="lj-panel">
            <h2>Alcance de la evidencia</h2>
            <ul>
              {r.limitaciones.map((x) => (
                <li key={x}>{x}</li>
              ))}
            </ul>
          </section>
        </>
      )}
      {tab === 'datos' && (
        <>
          <Evidencia caso={caso} />
          <details className="lj-panel">
            <summary>Intervalos calculados por visita y escenario</summary>
            <pre>{JSON.stringify({ visitas: r.visitas, escenarios: r.escenarios }, null, 2)}</pre>
          </details>
        </>
      )}
      {tab === 'metodo' && (
        <>
          <Bases />
          <section className="lj-panel">
            <h2>
              {d.tipo === 'ANALISIS_DIA'
                ? 'Criterios aplicados automáticamente'
                : 'Condiciones congeladas de esta ejecución'}
            </h2>
            <p>
              Rutas competidoras incluidas:{' '}
              {r.rutasCompetidoras.map(ruta).join(', ') || 'Sin datos'}
            </p>
            {d.tipo === 'ANALISIS_DIA' ? (
              <p>
                Se aplican las fórmulas mostradas arriba, sin alterar duraciones, agregar capacidad,
                inferir llegadas ni elegir un perfil TCQSM. Los valores ausentes permanecen como no
                evaluables.
              </p>
            ) : (
              <pre>{JSON.stringify(d.condiciones, null, 2)}</pre>
            )}
            <p className="lj-mono">
              Ejecución: {ejecucion.id}
              <br />
              SHA-256: {ejecucion.huella}
            </p>
            <p>
              {d.tipo === 'ANALISIS_DIA'
                ? 'Criterios predeterminados aplicados a observaciones; no se generan escenarios ni se elige un perfil TCQSM sin contexto verificado.'
                : 'Las decisiones empatan si no hay mejora estricta. La recomendación exige no reducir completados ni aumentar espera de otra ruta.'}{' '}
              La mejora económica no se estima.
            </p>
          </section>
        </>
      )}
    </div>
  );
}
function Propuesta({ ejecucion, onVolver, onResultado }) {
  const caso = ejecucion.caso,
    rutas = ejecucion.documento.rutas;
  const [condiciones, setCondiciones] = useState({
    inicioExteriorComoLlegada: false,
    posicionMedida: '',
    capacidadAdicional: 0,
    factorEstres: 1.25,
    justificacion: '',
    perfil: 'SIN_PERFIL',
    contextoPerfil: '',
  });
  const [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const lock = useRef(false);
  const campo = (key, value) => setCondiciones((c) => ({ ...c, [key]: value }));
  const recursos = caso.snapshot.puntos.filter((p) =>
    caso.visitas.some((v) => rutas.includes(v.ramal) && v.lector === p.lector),
  );
  const valida =
    condiciones.justificacion.trim() &&
    Number.isFinite(condiciones.factorEstres) &&
    condiciones.factorEstres >= 1 &&
    condiciones.factorEstres <= 2 &&
    Number.isInteger(condiciones.capacidadAdicional) &&
    condiciones.capacidadAdicional >= 0 &&
    condiciones.capacidadAdicional <= 5 &&
    (!condiciones.capacidadAdicional ||
      recursos.some((p) => p.codigo === condiciones.posicionMedida)) &&
    (condiciones.perfil === 'SIN_PERFIL' || condiciones.contextoPerfil.trim());
  async function ejecutar() {
    if (lock.current || !valida) return;
    lock.current = true;
    setBusy(true);
    setError('');
    try {
      onResultado(await laboratorioService.proponer(caso.id, rutas, condiciones, ejecucion.id));
    } catch (e) {
      setError(`${e.message} Si perdiste la conexión, consulta el historial antes de repetir.`);
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <div className="lj-stack">
      <div>
        <button disabled={busy} onClick={onVolver}>
          <ArrowLeft size={16} /> Volver al análisis del día
        </button>
      </div>
      <header>
        <p className="lj-eyebrow">Exploración opcional</p>
        <h1>Evaluar propuesta de mejora</h1>
        <p className="lj-muted">
          El diagnóstico original ya está guardado. Esta comparación creará otro registro vinculado
          a él.
        </p>
      </header>
      <Resumen caso={caso} />
      <p>
        Rutas conservadas: {rutas.map(ruta).join(', ')}. Los recursos se suponen disponibles durante
        las 24 horas del horizonte del modelo; no es un horario operativo verificado.
      </p>
      <section className="lj-panel lj-stack">
        <h3>Condiciones hipotéticas del ensayo</h3>
        <p>
          No se modifican las observaciones. Base y mayor exigencia mantienen las llegadas; el
          estrés multiplica la duración del recurso. La medida añade capacidad únicamente en el
          recurso elegido.
        </p>
        <label className="lj-check">
          <input
            type="checkbox"
            checked={condiciones.inicioExteriorComoLlegada}
            onChange={(e) => campo('inicioExteriorComoLlegada', e.target.checked)}
          />
          <span>
            Para el modelo exterior, usar el inicio observado como llegada hipotética al recurso.
            Reconozco que esto no demuestra espera real ni simultaneidad observada.
          </span>
        </label>
        <div className="lj-form-grid">
          <label>
            Factor de duración bajo mayor exigencia
            <input
              type="number"
              min="1"
              max="2"
              step="0.05"
              value={condiciones.factorEstres}
              onChange={(e) => campo('factorEstres', Number(e.target.value))}
            />
          </label>
          <label>
            Recurso de la medida
            <select
              value={condiciones.posicionMedida}
              onChange={(e) => campo('posicionMedida', e.target.value)}
            >
              <option value="">Sin recurso seleccionado</option>
              {recursos.map((p) => (
                <option key={p.codigo} value={p.codigo}>
                  {p.codigo} · capacidad {p.capacidad}
                </option>
              ))}
            </select>
          </label>
          <label>
            Capacidad adicional hipotética
            <input
              type="number"
              min="0"
              max="5"
              step="1"
              value={condiciones.capacidadAdicional}
              onChange={(e) => campo('capacidadAdicional', Number(e.target.value))}
            />
          </label>
          <label>
            Perfil de referencia TCQSM
            <select value={condiciones.perfil} onChange={(e) => campo('perfil', e.target.value)}>
              <option value="SIN_PERFIL">Sin perfil justificado</option>
              <option value="FUERA_CENTRO">Fuera del centro urbano</option>
              <option value="CENTRO">Centro urbano</option>
            </select>
          </label>
        </div>
        {condiciones.perfil !== 'SIN_PERFIL' && (
          <label>
            Justificación del contexto del perfil
            <textarea
              value={condiciones.contextoPerfil}
              maxLength={2000}
              onChange={(e) => campo('contextoPerfil', e.target.value)}
            />
          </label>
        )}
        <label>
          Fundamento de la medida, supuestos y restricciones pendientes
          <textarea
            value={condiciones.justificacion}
            maxLength={2000}
            onChange={(e) => campo('justificacion', e.target.value)}
            placeholder="Explica qué decisión quieres ensayar y qué tendría que verificar el operador."
          />
        </label>
      </section>
      {error && (
        <p role="alert" className="lj-error">
          {error}
        </p>
      )}
      <div className="lj-actions">
        <button disabled={busy} onClick={onVolver}>
          Cancelar propuesta
        </button>
        <button className="lj-primary" disabled={busy || !valida} onClick={ejecutar}>
          {busy ? 'Comparando y guardando…' : 'Comparar propuesta'}
        </button>
      </div>
    </div>
  );
}
function Preparar({ caso, onVolver, onResultado }) {
  const [umbral, setUmbral] = useState(5);
  const [paso, setPaso] = useState(0),
    [rutas, setRutas] = useState(caso.rutas),
    [busy, setBusy] = useState(false),
    [error, setError] = useState('');
  const lock = useRef(false),
    titulo = useRef(null);
  const recursos = caso.snapshot.puntos.filter((p) =>
    caso.visitas.some((v) => rutas.includes(v.ramal) && v.lector === p.lector),
  );
  const competidoras = [
    ...new Set(
      caso.visitas.filter((v) => recursos.some((p) => p.lector === v.lector)).map((v) => v.ramal),
    ),
  ];
  const visitas = caso.visitas.filter((v) => rutas.includes(v.ramal));
  const completas = visitas.filter((v) => Number.isFinite(v.fin) && v.fin > v.inicio);
  const esperas = completas.filter((v) => Number.isFinite(v.llegada) && v.inicio >= v.llegada);
  const valida = rutas.length > 0 && Number.isFinite(umbral) && umbral > 0 && umbral <= 120;
  async function ejecutar() {
    if (lock.current || !valida) return;
    lock.current = true;
    setBusy(true);
    setError('');
    try {
      onResultado(await laboratorioService.analizar(caso.id, rutas, umbral));
    } catch (e) {
      setError(
        `${e.message} Si perdiste la conexión, consulta el historial antes de repetir: el servidor pudo haber guardado el análisis.`,
      );
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <div className="lj-stack">
      <div className="lj-actions">
        <button disabled={busy} onClick={onVolver}>
          <ArrowLeft size={16} /> Análisis anteriores
        </button>
        <button onClick={() => exportar(caso)}>
          <Download size={16} /> Exportar caso
        </button>
      </div>
      <header>
        <p className="lj-eyebrow">Nuevo análisis histórico</p>
        <h1>Preparar jornada</h1>
        <p className="lj-muted">
          Elige las rutas y revisa las bases predeterminadas. El sistema analizará lo que los
          registros permiten demostrar.
        </p>
      </header>
      <Resumen caso={caso} />
      <ol className="lj-steps">
        {['Datos y alcance', 'Criterios predeterminados', 'Revisar y ejecutar'].map((s, i) => (
          <li key={s} aria-current={paso === i ? 'step' : undefined}>
            <button disabled={busy} onClick={() => setPaso(i)}>
              <span>{paso > i ? <Check size={15} /> : i + 1}</span>
              {s}
            </button>
          </li>
        ))}
      </ol>
      <h2 ref={titulo} tabIndex={-1}>
        {['1. Datos y alcance', '2. Criterios predeterminados', '3. Revisión final'][paso]}
      </h2>
      {paso === 0 && (
        <>
          <section className="lj-panel">
            <h3>Rutas a analizar</h3>
            <p className="lj-muted">
              La evidencia conserva el día completo. Las rutas que comparten un recurso se incluyen
              en la comparación para no trasladarles el problema.
            </p>
            <div className="lj-route-options">
              {caso.rutas.map((r) => (
                <label key={r}>
                  <input
                    type="checkbox"
                    checked={rutas.includes(r)}
                    onChange={(e) =>
                      setRutas((xs) => (e.target.checked ? [...xs, r] : xs.filter((x) => x !== r)))
                    }
                  />
                  {ruta(r)}
                </label>
              ))}
            </div>
            <p>
              Competencia por los recursos seleccionados:{' '}
              {competidoras.map(ruta).join(', ') || 'No identificada'}
            </p>
          </section>
          <div className="lj-stats">
            <Estadistica
              titulo="Espera registrada · día completo"
              valor={caso.observado.esperaRecurso}
            />
            <Estadistica
              titulo="Intercambio exterior · día completo"
              valor={caso.observado.intercambioExterior}
            />
          </div>
          <Evidencia caso={caso} />
        </>
      )}
      {paso === 1 && (
        <>
          {rutas.includes('RUTA_53C') && <MetasBloqueo53C />}
          <Bases />
          <section className="lj-panel lj-stack">
            <h3>Evaluación automática del día</h3>
            <label>
              Indicador secundario 53C: intervalo entre intercambios (minutos)
              <input
                type="number"
                min="0.01"
                max="120"
                step="0.1"
                value={umbral}
                onChange={(e) => setUmbral(Number(e.target.value))}
              />
            </label>
            <p>
              Valor predeterminado: 5 minutos. Menor al umbral: dentro del objetivo; igual o mayor:
              alerta. Se evalúa por lector y sentido. Es una meta definida por el usuario.
            </p>
            <p>
              No necesitas configurar factores, capacidad ni justificar supuestos. Se aplicarán las
              fórmulas predeterminadas a las rutas elegidas, conservando los tiempos registrados.
            </p>
            <div className="lj-table">
              <table>
                <caption>Disponibilidad en las rutas seleccionadas</caption>
                <thead>
                  <tr>
                    <th>Indicador</th>
                    <th>Muestras identificadas</th>
                    <th>Tratamiento predeterminado</th>
                  </tr>
                </thead>
                <tbody>
                  <tr>
                    <td>Duración de visitas</td>
                    <td>{completas.length}</td>
                    <td>
                      {completas.length
                        ? 'Calcular media, dispersión y máximos'
                        : 'Informar falta de intervalos completos'}
                    </td>
                  </tr>
                  <tr>
                    <td>Espera por recurso</td>
                    <td>{esperas.length}</td>
                    <td>
                      {esperas.length
                        ? 'Calcular solo llegadas explícitas'
                        : 'No evaluable; no se supone espera cero'}
                    </td>
                  </tr>
                  <tr>
                    <td>Retraso y cumplimiento</td>
                    <td>Sin programación verificada</td>
                    <td>No evaluable; no se inventan horarios</td>
                  </tr>
                  <tr>
                    <td>Utilización y fallo de parada</td>
                    <td>Disponibilidad operativa pendiente de verificar</td>
                    <td>No asignar porcentaje ni perfil de diseño sin evidencia</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <p>
              El bloqueo 53C se compara con las metas del ensayo. Los demás indicadores sin umbral
              local verificado se presentan como hallazgos descriptivos. Los datos faltantes no
              bloquean el resto del análisis.
            </p>
          </section>
        </>
      )}
      {paso === 2 && (
        <>
          <section className="lj-panel lj-stack">
            <h3>Revisión del análisis automático</h3>
            <dl className="lj-definition">
              <div>
                <dt>Rutas seleccionadas</dt>
                <dd>{rutas.map(ruta).join(', ') || 'Selecciona al menos una ruta'}</dd>
              </div>
              <div>
                <dt>Día de origen</dt>
                <dd>{caso.snapshot.fecha} · día civil completo en El Salvador</dd>
              </div>
              <div>
                <dt>Bases de evaluación</dt>
                <dd>
                  Para 53C: 60 s por intercambio, presupuesto de 60 s × intercambios y cumplimiento
                  mínimo de 80 % por carril. Metas experimentales, no límites legales.
                </dd>
              </div>
              <div>
                <dt>Datos ausentes</dt>
                <dd>Se identifican por indicador y no se rellenan con supuestos.</dd>
              </div>
              <div>
                <dt>Resultado</dt>
                <dd>
                  Métricas, gráficas, hallazgos y recomendaciones de investigación. Las propuestas
                  hipotéticas se exploran después, opcionalmente.
                </dd>
              </div>
            </dl>
          </section>
          <section className="lj-note">
            <ShieldCheck size={22} />
            <p>
              Al analizar se crea un registro nuevo e inmutable. No se alteran las lecturas ni el
              simulador anterior, y no se ejecutan cambios de capacidad o duración.
            </p>
          </section>
        </>
      )}
      {error && (
        <p role="alert" className="lj-error">
          {error}
        </p>
      )}
      <div className="lj-actions lj-footer">
        <button disabled={busy || paso === 0} onClick={() => setPaso((p) => p - 1)}>
          Anterior
        </button>
        {paso < 2 ? (
          <button
            className="lj-primary"
            disabled={!rutas.length}
            onClick={() => {
              setPaso((p) => p + 1);
              titulo.current?.focus();
            }}
          >
            Continuar <ArrowRight size={16} />
          </button>
        ) : (
          <button className="lj-primary" disabled={busy || !valida} onClick={ejecutar}>
            <FlaskConical size={17} />
            {busy ? 'Analizando y guardando…' : 'Analizar día'}
          </button>
        )}
      </div>
    </div>
  );
}
export function LaboratorioJornadas({ casoInicial = null, onHistorico, onLegado }) {
  const { entorno, canal } = useDataSource();
  const [caso, setCaso] = useState(casoInicial),
    [resultado, setResultado] = useState(null),
    [registros, setRegistros] = useState([]),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(''),
    [revision, setRevision] = useState(0);
  const [cargado, setCargado] = useState(false);
  const viva = useRef(true);
  useEffect(() => {
    viva.current = true;
    return () => {
      viva.current = false;
    };
  }, []);
  useEffect(() => {
    let vigente = true;
    laboratorioService
      .listar(entorno, canal)
      .then((r) => {
        if (vigente) {
          setRegistros(r);
          setError('');
          setCargado(true);
        }
      })
      .catch((e) => {
        if (vigente) {
          setError(e.message);
          setCargado(true);
        }
      });
    return () => {
      vigente = false;
    };
  }, [entorno, canal, revision]);
  async function abrir(id) {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      const r = await laboratorioService.obtener(id);
      if (viva.current) setResultado(r);
    } catch (e) {
      if (viva.current) setError(e.message);
    } finally {
      if (viva.current) setBusy(false);
    }
  }
  const volver = () => {
    setCaso(null);
    setResultado(null);
    setRevision((r) => r + 1);
  };
  return (
    <div className="lj-root">
      {resultado ? (
        <Resultado
          key={resultado.id}
          ejecucion={resultado}
          onVolver={volver}
          onAbrirOrigen={abrir}
          onResultado={(r) => {
            if (viva.current) setResultado(r);
          }}
        />
      ) : caso ? (
        <Preparar
          caso={caso}
          onVolver={volver}
          onResultado={(r) => {
            if (viva.current) setResultado(r);
          }}
        />
      ) : (
        <div className="lj-stack">
          <header className="lj-heading">
            <div>
              <p className="lj-eyebrow">Laboratorio científico</p>
              <h1>Análisis de jornadas</h1>
              <p className="lj-muted">
                Evidencia histórica, decisiones explícitas y resultados reproducibles.
              </p>
            </div>
            <button className="lj-primary" onClick={onHistorico}>
              Elegir día del histórico <ArrowRight size={16} />
            </button>
          </header>
          <div className="lj-note">
            <ShieldCheck size={22} />
            <p>
              Las lecturas de origen se conservan. Cada ejecución guarda su día, fuente, rutas,
              condiciones y versión del método. Fuente actual: {entorno} · {canal}.
            </p>
          </div>
          <section className="lj-panel">
            <div className="lj-heading">
              <h2>
                <History size={19} /> Análisis anteriores
              </h2>
              <button disabled={busy} onClick={() => setRevision((r) => r + 1)}>
                Actualizar
              </button>
            </div>
            {error && (
              <p role="alert" className="lj-error">
                {error}
              </p>
            )}
            {!cargado && <p role="status">Consultando análisis guardados…</p>}
            {cargado && !registros.length && !error ? (
              <div className="lj-empty">
                <FlaskConical size={32} />
                <h3>Todavía no hay análisis de esta fuente</h3>
                <p>
                  Selecciona un día del histórico y revisa los datos antes de iniciar. Aquí
                  aparecerán las ejecuciones guardadas.
                </p>
                <button onClick={onHistorico}>Ir al histórico</button>
              </div>
            ) : (
              !!registros.length && (
                <div className="lj-table">
                  <table>
                    <caption>
                      Ejecuciones guardadas · {entorno} · {canal}
                    </caption>
                    <thead>
                      <tr>
                        <th>Día de origen</th>
                        <th>Ejecutado</th>
                        <th>Rutas / tipo</th>
                        <th>Estado</th>
                        <th>Resultado</th>
                      </tr>
                    </thead>
                    <tbody>
                      {registros.map((r) => (
                        <tr key={r.id}>
                          <td>
                            {r.fecha}
                            <small>
                              {r.entorno} · {r.canal}
                            </small>
                          </td>
                          <td>
                            {fechaHora(r.creado_ms)}
                            <small>{r.usuario}</small>
                          </td>
                          <td>
                            {JSON.parse(r.rutas).map(ruta).join(', ')}
                            <small>
                              {r.tipo === 'ANALISIS_DIA'
                                ? 'Análisis del día'
                                : r.tipo === 'PROPUESTA'
                                  ? 'Propuesta'
                                  : 'Análisis anterior'}
                            </small>
                          </td>
                          <td>{etiquetas[r.estado]}</td>
                          <td>
                            <button disabled={busy} onClick={() => abrir(r.id)}>
                              Ver análisis
                            </button>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )
            )}
          </section>
          <details className="lj-panel">
            <summary>Simulador anterior</summary>
            <p>
              La herramienta anterior se conserva como acceso separado. Sus controles y experimentos
              siguen disponibles.
            </p>
            <button onClick={onLegado}>Abrir simulador anterior</button>
          </details>
        </div>
      )}
    </div>
  );
}
