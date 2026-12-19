import { getAppConfig } from '../../hooks/useAppConfig.js';
import { useRef, useState } from 'react';
import { EvaluacionVariacion } from './EvaluacionVariacion.jsx';

const fmt = (v) =>
  Number.isFinite(v)
    ? v.toLocaleString(getAppConfig().idioma, { maximumFractionDigits: 6 })
    : 'Sin muestra';
function descargar(nombre, datos) {
  const url = URL.createObjectURL(
    new Blob([JSON.stringify(datos, null, 2)], { type: 'application/json' }),
  );
  const enlace = document.createElement('a');
  enlace.href = url;
  enlace.download = nombre;
  enlace.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
function diferencia(valor) {
  if (!Number.isFinite(valor)) return 'Sin comparación: hay viajes pendientes.';
  const redondeado = Math.round(valor * 1e6) / 1e6;
  if (redondeado === 0) return 'Igual que el escenario base.';
  return `${fmt(Math.abs(redondeado))} min ${redondeado < 0 ? 'menos' : 'más'} que la base.`;
}
function explicacion(c) {
  const mejores = c.mejores.map(fmt).join(' y ');
  if (!c.comparable)
    return {
      titulo: 'Amplía el tiempo del escenario',
      texto:
        'En alguna opción quedaron viajes sin terminar. Aumenta el horizonte en Preparar escenario y vuelve a comparar para evaluar todos los viajes.',
    };
  if (c.conclusion === 'BASE_ENTRE_MEJORES')
    return {
      titulo: 'El umbral actual está entre las mejores opciones',
      texto:
        c.mejores.length > 1
          ? `Los umbrales ${mejores} min empatan en retraso y espera. Este caso no muestra una ventaja para cambiar el umbral actual.`
          : 'Ninguna de las alternativas evaluadas mejora el criterio de retraso y espera del umbral actual.',
    };
  if (c.mejores.length > 1)
    return {
      titulo: 'Hay varias opciones con el mismo mejor resultado',
      texto: `Los umbrales ${mejores} min empatan y mejoran el criterio frente a la base. Puedes revisar cualquiera; no hay un ganador único.`,
    };
  return {
    titulo: `${mejores} min obtiene el mejor resultado de este caso`,
    texto:
      'Esta opción mejora el retraso medio o, cuando este empata, la espera media. Revisa el recorrido antes de decidir.',
  };
}

export function ComparadorUmbrales({ caso, busy, pendiente, solicitar, onPreparar, onVer }) {
  const [modo, setModo] = useState('fijo');
  const [valores, setValores] = useState([3, 5, 7]);
  const [personalizado, setPersonalizado] = useState('');
  const [comparacion, setComparacion] = useState(null);
  const [seleccion, setSeleccion] = useState(null);
  const [firma, setFirma] = useState('');
  const [firmaValores, setFirmaValores] = useState('');
  const [error, setError] = useState('');
  const [evaluando, setEvaluando] = useState(false);
  const lock = useRef(false);
  const opciones = [...new Set([...valores, caso.umbral])].sort((a, b) => a - b);
  const disponibles = [...new Set([3, 5, 7, ...valores, caso.umbral])].sort((a, b) => a - b);
  const opcion = comparacion?.opciones.find((o) => o.umbral === seleccion);
  const cambiado =
    comparacion && (JSON.stringify(caso) !== firma || JSON.stringify(opciones) !== firmaValores);
  const resumen = comparacion ? explicacion(comparacion) : null;

  function alternar(u) {
    if (busy || u === caso.umbral) return;
    setError('');
    if (valores.includes(u)) setValores((v) => v.filter((x) => x !== u));
    else if (valores.length < 12) setValores((v) => [...v, u]);
    else setError('Puedes seleccionar hasta 12 valores; la base se añade automáticamente.');
  }
  function agregar(e) {
    e.preventDefault();
    const n = Number(personalizado);
    if (!personalizado.trim() || !Number.isFinite(n) || n < 0 || n > 120) {
      setError('Escribe un valor entre 0 y 120 minutos.');
      return;
    }
    if (opciones.includes(n)) {
      setError('Ese umbral ya está incluido.');
      return;
    }
    if (valores.length >= 12) {
      setError('Quita una opción antes de añadir otra.');
      return;
    }
    setValores((v) => [...v, n]);
    setPersonalizado('');
    setError('');
  }
  async function comparar() {
    if (busy || pendiente || lock.current || !caso.viajes.length) return;
    if (opciones.length < 2) {
      setError('Selecciona al menos una opción distinta del umbral actual.');
      return;
    }
    if (personalizado.trim()) {
      setError('Añade el valor escrito o vacía ese campo antes de comparar.');
      return;
    }
    const copia = JSON.parse(JSON.stringify(caso));
    // Si solo se seleccionó la base, la comprobación anterior impide enviarla sola.
    const lista = [...valores];
    lock.current = true;
    setEvaluando(true);
    setError('');
    try {
      const r = await solicitar('/api/experimentos/comparar-umbrales', {
        caso: copia,
        umbrales: lista,
      });
      if (!r) return;
      if (
        r.version !== 1 ||
        !Array.isArray(r.opciones) ||
        !r.opciones.length ||
        !Array.isArray(r.mejores)
      ) {
        setError('El backend devolvió una comparación incompatible.');
        return;
      }
      const base = r.opciones.find((o) => o.base);
      setComparacion(r);
      setFirma(JSON.stringify(copia));
      setFirmaValores(JSON.stringify(opciones));
      setSeleccion(
        r.mejores.includes(base?.umbral)
          ? base.umbral
          : (r.mejores[0] ?? base?.umbral ?? r.opciones[0].umbral),
      );
    } finally {
      lock.current = false;
      setEvaluando(false);
    }
  }
  function casoOpcion() {
    return { ...comparacion.casoBase, umbral: opcion.umbral };
  }

  return (
    <section className="lab-comparator" aria-label="Comparar opciones de descanso">
      <header>
        <h3>¿Con cuánto tiempo conviene llamar al autobús?</h3>
        <p>
          Compara los mismos viajes cambiando únicamente el umbral. La base actual es{' '}
          <strong>{fmt(caso.umbral)} min</strong>.
        </p>
      </header>
      <nav className="lab-flow" aria-label="Tipo de comparación">
        <button type="button" aria-pressed={modo === 'fijo'} onClick={() => setModo('fijo')}>
          Un caso fijo
        </button>
        <button
          type="button"
          aria-pressed={modo === 'variacion'}
          onClick={() => setModo('variacion')}
        >
          Distintas condiciones
        </button>
      </nav>
      <details className="lab-help">
        <summary>¿Qué cambia este valor?</summary>
        <p>
          Después del descanso, el autobús solicita andén cuando faltan estos minutos para su salida
          prevista. En D y E, si al terminar el desembarque ya queda ese tiempo o menos, conserva su
          andén para abordar.
        </p>
        <p>
          La llamada no garantiza un lugar libre. Si la posición está ocupada, el autobús espera
          según las reglas del motor.
        </p>
      </details>
      <fieldset disabled={busy} className="lab-choice-field">
        <legend>Opciones que quieres evaluar</legend>
        <div className="lab-choice-list">
          {disponibles.map((u) => (
            <button
              key={u}
              type="button"
              aria-pressed={opciones.includes(u)}
              disabled={u === caso.umbral}
              onClick={() => alternar(u)}
            >
              {fmt(u)} min
              {u === caso.umbral
                ? ' · base incluida'
                : opciones.includes(u)
                  ? ' · seleccionado'
                  : ''}
            </button>
          ))}
        </div>
        <form className="lab-actions" onSubmit={agregar}>
          <label>
            Otro valor en minutos
            <input
              type="number"
              min="0"
              max="120"
              step="any"
              value={personalizado}
              onChange={(e) => setPersonalizado(e.target.value)}
              placeholder="Ej.: 4"
            />
          </label>
          <button type="submit">Añadir opción</button>
        </form>
      </fieldset>
      {pendiente && (
        <p className="lab-notice">
          Hay un viaje sin guardar.{' '}
          <button type="button" onClick={onPreparar}>
            Volver y guardarlo
          </button>
        </p>
      )}
      {error && (
        <p className="lab-error" role="alert">
          {error}
        </p>
      )}
      <div hidden={modo !== 'fijo'}>
        <div className="lab-actions">
          <button
            className="lab-primary"
            type="button"
            disabled={busy || pendiente || !caso.viajes.length}
            onClick={comparar}
          >
            {evaluando ? 'Comparando…' : `Comparar ${opciones.length} opciones`}
          </button>
          <span role="status">
            {evaluando
              ? 'Evaluando los mismos viajes con cada umbral. Espera el resultado.'
              : 'Objetivo: menos retraso; en empate, menos espera.'}
          </span>
        </div>
        {comparacion && (
          <section className="lab-comparison-result" aria-label="Resultado de la comparación">
            {cambiado && (
              <p className="lab-notice">
                Cambiaste el escenario o las opciones. Lo que ves abajo pertenece a la comparación
                anterior.
              </p>
            )}
            <div className="lab-verdict" role="status">
              <p className="lab-eyebrow">Resultado · {comparacion.casoBase.nombre}</p>
              <h3>{resumen.titulo}</h3>
              <p>{resumen.texto}</p>
              <p>
                {comparacion.casoBase.viajes.length} viajes · {fmt(comparacion.casoBase.horizonte)}{' '}
                min de escenario · base {fmt(comparacion.casoBase.umbral)} min.
              </p>
              {!comparacion.comparable && (
                <button type="button" onClick={onPreparar}>
                  Cambiar horizonte
                </button>
              )}
            </div>
            {comparacion.recomendacion && (
              <aside className="lab-notice" aria-label="Recomendación trazable">
                <strong>Recomendación explicada</strong>
                <p>
                  {comparacion.recomendacion.estado === 'DISPONIBLE'
                    ? `La alternativa ${fmt(comparacion.recomendacion.umbralRecomendado)} min es la mejor según el criterio declarado.`
                    : 'No hay evidencia suficiente para recomendar una alternativa.'}
                </p>
                <p className="text-xs">
                  Evidencia: {comparacion.recomendacion.evidencia?.viajes ?? 0} viajes, horizonte{' '}
                  {fmt(comparacion.recomendacion.evidencia?.horizonteMinutos)} min, base{' '}
                  {fmt(comparacion.recomendacion.baseUmbral)} min.
                </p>
                <p className="text-xs">
                  Restricciones: {comparacion.recomendacion.restricciones?.join(' ')}
                </p>
              </aside>
            )}
            <label className="lab-option-select">
              Explorar una opción
              <select
                value={seleccion ?? ''}
                onChange={(e) => setSeleccion(Number(e.target.value))}
              >
                {comparacion.opciones.map((o) => (
                  <option key={o.umbral} value={o.umbral}>
                    {fmt(o.umbral)} min{o.base ? ' · base' : ''}
                    {comparacion.mejores.includes(o.umbral) ? ' · mejor resultado' : ''}
                  </option>
                ))}
              </select>
            </label>
            {opcion && (
              <>
                <div className="lab-cards">
                  <div>
                    <span>Retraso promedio por salida</span>
                    <strong>
                      {fmt(opcion.resumen.retrasoMedioSalida)}
                      {opcion.resumen.retrasoMedioSalida != null ? ' min' : ''}
                    </strong>
                    <small>{diferencia(opcion.cambioRetrasoMin)}</small>
                  </div>
                  <div>
                    <span>Espera promedio por viaje</span>
                    <strong>
                      {fmt(opcion.resumen.esperaMediaCompletos)}
                      {opcion.resumen.esperaMediaCompletos != null ? ' min' : ''}
                    </strong>
                    <small>{diferencia(opcion.cambioEsperaMin)}</small>
                  </div>
                  <div>
                    <span>Viajes terminados</span>
                    <strong>
                      {opcion.resumen.despachos} / {opcion.resumen.llegadas}
                    </strong>
                    <small>{opcion.resumen.abiertos} pendientes al cierre.</small>
                  </div>
                </div>
                {!comparacion.comparable && (
                  <p>
                    Las medias mostradas incluyen solo los viajes terminados. No se elige un ganador
                    mientras alguna opción tenga pendientes.
                  </p>
                )}
                <div className="lab-actions">
                  <button
                    type="button"
                    disabled={busy || pendiente}
                    onClick={() => onVer(casoOpcion())}
                  >
                    Ver qué pasó con {fmt(opcion.umbral)} min
                  </button>
                  <button
                    type="button"
                    onClick={() => descargar('sotransco-caso-umbral.json', casoOpcion())}
                  >
                    Guardar este caso
                  </button>
                </div>
              </>
            )}
            <details className="lab-panel">
              <summary>Ver todas las cifras</summary>
              <div
                className="lab-table"
                role="region"
                tabIndex={0}
                aria-label="Resultados de todos los umbrales"
              >
                <table>
                  <thead>
                    <tr>
                      <th>Umbral · min</th>
                      <th>Retraso medio · min</th>
                      <th>Espera media · min</th>
                      <th>Sin terminar</th>
                      <th>Evaluación</th>
                    </tr>
                  </thead>
                  <tbody>
                    {comparacion.opciones.map((o) => (
                      <tr key={o.umbral}>
                        <th>
                          {fmt(o.umbral)}
                          {o.base ? ' · base' : ''}
                        </th>
                        <td>{fmt(o.resumen.retrasoMedioSalida)}</td>
                        <td>{fmt(o.resumen.esperaMediaCompletos)}</td>
                        <td>{o.resumen.abiertos}</td>
                        <td>
                          {!comparacion.comparable
                            ? 'Pendiente de evaluar con más tiempo'
                            : comparacion.mejores.includes(o.umbral)
                              ? 'Mejor resultado'
                              : 'No mejora el mejor resultado'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <p>
                {comparacion.criterio} Se comparan los indicadores redondeados a seis decimales de
                minuto; los empates se conservan.
              </p>
            </details>
            <details className="lab-help">
              <summary>Alcance de este resultado</summary>
              <p>
                El mejor resultado se refiere a estos viajes y a los umbrales evaluados. Esta
                comparación mantiene fijos los tiempos. Usa Distintas condiciones para explorar
                variaciones; cambiar la demanda requiere preparar otro escenario.
              </p>
              <p>
                Es una comparación simulada. No modifica Settings ni cambia la operación real.
                Guarda el informe antes de salir de Simulación.
              </p>
            </details>
            <button
              type="button"
              onClick={() => descargar('sotransco-comparacion-umbrales.json', comparacion)}
            >
              Guardar informe de comparación
            </button>
          </section>
        )}
      </div>
      <div hidden={modo !== 'variacion'}>
        <EvaluacionVariacion
          caso={caso}
          umbrales={valores}
          busy={busy}
          pendiente={pendiente}
          valorPendiente={Boolean(personalizado.trim())}
          solicitar={solicitar}
          onPreparar={onPreparar}
          onVer={onVer}
        />
      </div>
    </section>
  );
}
