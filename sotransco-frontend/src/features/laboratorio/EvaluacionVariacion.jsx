import { getAppConfig } from '../../hooks/useAppConfig.js';
import { useRef, useState } from 'react';

const fmt = (v) =>
  Number.isFinite(v)
    ? v.toLocaleString(getAppConfig().idioma, { maximumFractionDigits: 3 })
    : 'Sin resumen';
const exacto = (v) =>
  Number.isFinite(v) ? v.toLocaleString(getAppConfig().idioma, { maximumFractionDigits: 6 }) : '—';
function guardar(nombre, datos) {
  const url = URL.createObjectURL(
    new Blob([JSON.stringify(datos, null, 2)], { type: 'application/json' }),
  );
  const enlace = document.createElement('a');
  enlace.href = url;
  enlace.download = nombre;
  enlace.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
function conclusion(r) {
  const lista = r.mejores.map(fmt).join(' y ');
  if (!r.comparable)
    return [
      'Todavía no podemos comparar todos los viajes',
      'Alguna opción dejó viajes sin terminar. Aumenta el tiempo del escenario y repite la evaluación completa.',
    ];
  if (r.conclusion === 'BASE_ENTRE_MEJORES')
    return [
      'La base está entre las mejores medias observadas',
      `Mejores resultados medios: ${lista} min. En esta muestra no hay una ventaja en el criterio elegido para cambiar la base.`,
    ];
  return r.mejores.length > 1
    ? [
        'Varias opciones empatan en la mejor media',
        `Los umbrales ${lista} min empatan en retraso medio y espera media. Revisa cuántas veces mejoran o empeoran frente a la base.`,
      ]
    : [
        `${lista} min obtiene la mejor media de esta evaluación`,
        'Es un resultado bajo los supuestos elegidos. Revisa también la variación y las repeticiones en que esta opción empeora.',
      ];
}

export function EvaluacionVariacion({
  caso,
  umbrales,
  busy,
  pendiente,
  valorPendiente,
  solicitar,
  onPreparar,
  onVer,
}) {
  const [llegada, setLlegada] = useState(1);
  const [servicio, setServicio] = useState(20);
  const [cantidad, setCantidad] = useState(20);
  const [semilla, setSemilla] = useState('5301');
  const [resultado, setResultado] = useState(null);
  const [seleccion, setSeleccion] = useState(null);
  const [repeticion, setRepeticion] = useState(1);
  const [firma, setFirma] = useState('');
  const [error, setError] = useState('');
  const [evaluando, setEvaluando] = useState(false);
  const lock = useRef(false);
  const opcionesActuales = [...new Set([...umbrales, caso.umbral])].sort((a, b) => a - b);
  const maxRepeticiones = Math.min(
    50,
    Math.floor(6000 / Math.max(1, opcionesActuales.length * caso.viajes.length)),
  );
  const configuracion = {
    caso,
    umbrales: opcionesActuales,
    repeticiones: cantidad,
    semilla: Number(semilla),
    variacionLlegadaMin: llegada,
    variacionServicioPct: servicio,
  };
  const cambiado = resultado && firma !== JSON.stringify(configuracion);
  const opcion = resultado?.opciones.find((o) => o.umbral === seleccion);
  const replica = resultado?.repeticiones[repeticion - 1];
  const medicion = replica?.opciones.find((o) => o.umbral === seleccion);
  const mensaje = resultado ? conclusion(resultado) : null;
  const bloqueado = busy || pendiente || valorPendiente || !caso.viajes.length;

  async function evaluar() {
    if (bloqueado || lock.current) return;
    if (opcionesActuales.length < 2 || opcionesActuales.length > 6) {
      setError('En este modo elige entre 2 y 6 umbrales contando la base.');
      return;
    }
    if (cantidad > maxRepeticiones) {
      setError(`Con estos viajes y opciones, elige como máximo ${maxRepeticiones} repeticiones.`);
      return;
    }
    if (
      !semilla.trim() ||
      !Number.isInteger(Number(semilla)) ||
      Number(semilla) < 0 ||
      Number(semilla) > 2147483647
    ) {
      setError('El código para repetir debe ser un entero entre 0 y 2147483647.');
      return;
    }
    const copia = JSON.parse(JSON.stringify(configuracion));
    lock.current = true;
    setEvaluando(true);
    setError('');
    try {
      const r = await solicitar('/api/experimentos/evaluar-variacion', copia);
      if (!r) return;
      if (
        r.version !== 1 ||
        !Array.isArray(r.opciones) ||
        !r.opciones.length ||
        !Array.isArray(r.repeticiones) ||
        !r.repeticiones.length ||
        !Array.isArray(r.mejores)
      ) {
        setError('El backend devolvió una evaluación incompatible.');
        return;
      }
      const base = r.opciones.find((o) => o.base);
      setResultado(r);
      setFirma(JSON.stringify(copia));
      setRepeticion(1);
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
  function casoSeleccionado() {
    return { ...replica.caso, umbral: seleccion };
  }
  function buscarMayorRetraso() {
    // Cuando hay pendientes, mostrar primero una repetición incompleta ayuda a diagnosticar el cierre.
    const ordenadas = [...resultado.repeticiones].sort((a, b) => {
      const x = a.opciones.find((o) => o.umbral === seleccion).resumen;
      const y = b.opciones.find((o) => o.umbral === seleccion).resumen;
      return (
        y.abiertos - x.abiertos ||
        (y.retrasoMedioSalida ?? -1) - (x.retrasoMedioSalida ?? -1) ||
        a.numero - b.numero
      );
    });
    setRepeticion(ordenadas[0].numero);
  }

  return (
    <section aria-label="Evaluar en distintas condiciones">
      <h3>¿Se mantiene el resultado cuando cambian los tiempos?</h3>
      <p>
        Ajusta dos límites de variación. El sistema generará casos y usará exactamente los mismos
        viajes para cada umbral.
      </p>
      <fieldset disabled={busy} className="lab-variation-controls">
        <legend>Supuestos de prueba</legend>
        <label>
          Llegadas: hasta {fmt(llegada)} min antes o después
          <input
            type="range"
            min="0"
            max="30"
            step="0.25"
            value={llegada}
            onChange={(e) => setLlegada(Number(e.target.value))}
          />
          <small>Se mantienen dentro del escenario y antes o a la hora de salida prevista.</small>
        </label>
        <label>
          Atención de pasajeros: hasta {fmt(servicio)} % menos o más
          <input
            type="range"
            min="0"
            max="80"
            step="1"
            value={servicio}
            onChange={(e) => setServicio(Number(e.target.value))}
          />
          <small>Varía desembarque, abordaje o intercambio según el flujo de cada ruta.</small>
        </label>
        <label>
          Cuántas veces repetir
          <select value={cantidad} onChange={(e) => setCantidad(Number(e.target.value))}>
            {[10, 20, 50].map((n) => (
              <option key={n} value={n} disabled={n > maxRepeticiones}>
                {n} repeticiones
              </option>
            ))}
          </select>
        </label>
        <details className="lab-help">
          <summary>Reproducir los mismos casos</summary>
          <label>
            Código para repetir
            <input
              type="number"
              min="0"
              max="2147483647"
              step="1"
              value={semilla}
              onChange={(e) => setSemilla(e.target.value)}
            />
          </label>
          <p>
            Conserva este código, el escenario y las opciones para obtener los mismos casos con la
            misma versión del generador. Cámbialo para explorar otra muestra.
          </p>
        </details>
      </fieldset>
      <p className="lab-notice">
        Estos límites son supuestos de prueba; todavía no se ajustan automáticamente a mediciones
        reales. Se eligen tiempos de forma uniforme dentro del intervalo permitido.
      </p>
      {valorPendiente && (
        <p className="lab-notice">
          Hay un umbral escrito sin añadir. Pulsa Añadir opción o vacía ese campo.
        </p>
      )}
      {cantidad > maxRepeticiones && (
        <p className="lab-notice">
          Para estos viajes y opciones, reduce las repeticiones a {maxRepeticiones} o menos.
        </p>
      )}
      {error && (
        <p role="alert" className="lab-error">
          {error}
        </p>
      )}
      <div className="lab-actions">
        <button type="button" className="lab-primary" disabled={bloqueado} onClick={evaluar}>
          {evaluando ? 'Evaluando…' : 'Evaluar en distintas condiciones'}
        </button>
        <span role="status">
          {evaluando
            ? `Calculando ${cantidad} repeticiones para cada opción. Espera el resultado completo.`
            : `${cantidad} repeticiones · ${opcionesActuales.length} umbrales`}
        </span>
      </div>
      {resultado && (
        <section className="lab-comparison-result" aria-label="Resultado con variación">
          {evaluando && (
            <p className="lab-notice">
              Calculando una nueva evaluación. Los resultados visibles abajo son los anteriores.
            </p>
          )}
          {cambiado && (
            <p className="lab-notice">
              Cambiaste las condiciones. Este resultado pertenece a la evaluación anterior.
            </p>
          )}
          <div className="lab-verdict" role="status">
            <p className="lab-eyebrow">
              Resultado observado · {resultado.configuracion.caso.nombre}
            </p>
            <h3>{mensaje[0]}</h3>
            <p>{mensaje[1]}</p>
            <p>
              {resultado.configuracion.repeticiones} repeticiones · base{' '}
              {fmt(resultado.configuracion.caso.umbral)} min · escenario de{' '}
              {fmt(resultado.configuracion.caso.horizonte)} min.
            </p>
            {!resultado.comparable && (
              <button type="button" onClick={onPreparar}>
                Ampliar tiempo del escenario
              </button>
            )}
          </div>
          {resultado.casosDistintos === 1 && (
            <p className="lab-notice">
              Todas las repeticiones generaron el mismo caso. No hubo variación efectiva; repetirlo
              no aporta nueva información sobre incertidumbre.
            </p>
          )}
          <label className="lab-option-select">
            Explorar un umbral
            <select
              value={seleccion ?? ''}
              onChange={(e) => {
                setSeleccion(Number(e.target.value));
                setRepeticion(1);
              }}
            >
              {resultado.opciones.map((o) => (
                <option key={o.umbral} value={o.umbral}>
                  {fmt(o.umbral)} min{o.base ? ' · base' : ''}
                  {resultado.mejores.includes(o.umbral) ? ' · mejor media observada' : ''}
                </option>
              ))}
            </select>
          </label>
          {opcion && (
            <>
              <div className="lab-cards">
                <div>
                  <span>Retraso promedio</span>
                  <strong>
                    {opcion.retraso ? `${fmt(opcion.retraso.media)} min` : 'Pendiente'}
                  </strong>
                  <small>
                    {opcion.retraso
                      ? `Variación entre repeticiones: ${fmt(opcion.retraso.desviacion)} min`
                      : 'Hay viajes sin terminar en la evaluación.'}
                  </small>
                </div>
                <div>
                  <span>Espera promedio</span>
                  <strong>{opcion.espera ? `${fmt(opcion.espera.media)} min` : 'Pendiente'}</strong>
                  <small>
                    {opcion.espera
                      ? `Variación entre repeticiones: ${fmt(opcion.espera.desviacion)} min`
                      : 'Amplía el horizonte para comparar.'}
                  </small>
                </div>
                <div>
                  <span>Repeticiones con todos los viajes terminados</span>
                  <strong>
                    {opcion.repeticionesCompletas} / {resultado.configuracion.repeticiones}
                  </strong>
                  <small>
                    {opcion.viajesPendientes} viajes pendientes, sumando las repeticiones.
                  </small>
                </div>
              </div>
              {resultado.comparable && (
                <p className="lab-observed">
                  {opcion.base
                    ? 'Esta opción es la referencia de comparación.'
                    : `Frente a la base: mejora en ${opcion.mejora}, empata en ${opcion.empata} y empeora en ${opcion.empeora} de las ${resultado.configuracion.repeticiones} repeticiones.`}
                </p>
              )}
            </>
          )}
          <details className="lab-panel">
            <summary>Ver qué ocurrió en una repetición</summary>
            <div className="lab-actions">
              <label>
                Repetición
                <select value={repeticion} onChange={(e) => setRepeticion(Number(e.target.value))}>
                  {resultado.repeticiones.map((r) => (
                    <option key={r.numero} value={r.numero}>
                      Repetición {r.numero}
                      {r.completa ? '' : ' · hay opciones incompletas'}
                    </option>
                  ))}
                </select>
              </label>
              <button type="button" onClick={buscarMayorRetraso}>
                Buscar pendientes o mayor retraso
              </button>
            </div>
            {medicion && (
              <p>
                Umbral {fmt(seleccion)} min · {medicion.resumen.despachos} de{' '}
                {medicion.resumen.llegadas} viajes terminados · {medicion.resumen.abiertos}{' '}
                pendientes.
              </p>
            )}
            <div className="lab-actions">
              <button
                type="button"
                disabled={busy || pendiente}
                onClick={() => onVer(casoSeleccionado())}
              >
                Ver recorrido de esta repetición
              </button>
              <button
                type="button"
                onClick={() => guardar('sotransco-repeticion.json', casoSeleccionado())}
              >
                Guardar este caso
              </button>
            </div>
          </details>
          <details className="lab-panel">
            <summary>Ver estadísticas y comparación completa</summary>
            <div
              className="lab-table"
              role="region"
              tabIndex={0}
              aria-label="Estadísticas de todos los umbrales"
            >
              <table>
                <thead>
                  <tr>
                    <th>Umbral · min</th>
                    <th>Retraso medio · min</th>
                    <th>Desviación del retraso · min</th>
                    <th>Espera media · min</th>
                    <th>Mejora / empata / empeora frente a base</th>
                    <th>Repeticiones completas</th>
                  </tr>
                </thead>
                <tbody>
                  {resultado.opciones.map((o) => (
                    <tr key={o.umbral}>
                      <th>
                        {fmt(o.umbral)}
                        {o.base ? ' · base' : ''}
                      </th>
                      <td>{exacto(o.retraso?.media)}</td>
                      <td>{exacto(o.retraso?.desviacion)}</td>
                      <td>{exacto(o.espera?.media)}</td>
                      <td>
                        {resultado.comparable
                          ? `${o.mejora} / ${o.empata} / ${o.empeora}`
                          : 'No comparable'}
                      </td>
                      <td>
                        {o.repeticionesCompletas} / {resultado.configuracion.repeticiones}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {opcion?.diferenciaRetraso && (
              <p>
                Para el umbral seleccionado, diferencia media de retraso frente a la base:{' '}
                {exacto(opcion.diferenciaRetraso.media)} min; diferencia media de espera:{' '}
                {exacto(opcion.diferenciaEspera.media)} min. Negativo significa menos tiempo. Las
                diferencias se calculan entre opciones del mismo caso generado.
              </p>
            )}
            <p>
              La variación mostrada es la desviación estándar muestral entre promedios de las
              repeticiones. No es un intervalo de confianza ni la variación entre autobuses dentro
              de un solo caso.
            </p>
            <p>
              Las veces que mejora son frecuencias observadas de esta muestra; no garantizan la
              probabilidad de mejora futura. Si alguna repetición queda incompleta, se omiten las
              medias agregadas y no se selecciona una mejor opción.
            </p>
          </details>
          <details className="lab-help">
            <summary>Supuestos y límites utilizados</summary>
            <p>
              Llegadas: hasta {fmt(resultado.configuracion.variacionLlegadaMin)} min antes o
              después. Atención: hasta {fmt(resultado.configuracion.variacionServicioPct)} % menos o
              más. Código: {resultado.configuracion.semilla}.
            </p>
            <p>
              Los intervalos de llegada se recortan en cero, el horizonte y la salida prevista. Las
              duraciones se mantienen entre 0,01 y 120 minutos. Cerca de esos límites la variación
              deja de ser simétrica. Este modelo todavía no permite una llegada posterior a su
              salida prevista.
            </p>
            <p>
              Se conservan el número de viajes, las salidas previstas, las entradas y las
              capacidades. No se modelan aquí cancelaciones, cambios de ruta, más autobuses ni
              correlaciones por tráfico común.
            </p>
            <p>
              {resultado.criterio} Las comparaciones conservan empates a seis decimales de minuto.
              La mejor media de una muestra no es una recomendación validada para toda la operación.
            </p>
          </details>
          <p>
            Guarda la evaluación antes de salir de Simulación. Los casos generados se identifican
            como simulados y no modifican Settings ni la operación real.
          </p>
          <button
            type="button"
            onClick={() => guardar('sotransco-evaluacion-variacion.json', resultado)}
          >
            Guardar evaluación completa
          </button>
        </section>
      )}
    </section>
  );
}
