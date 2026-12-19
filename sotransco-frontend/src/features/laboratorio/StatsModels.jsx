import { useDataSource } from '../../hooks/useDataSource.js';
import { getAppConfig } from '../../hooks/useAppConfig.js';
import { fechaHora } from '../../utils/formatoRegional.js';
import { useEffect, useRef, useState } from 'react';
import { apiFetch } from '../../api/http.js';

const REFERENCIA_KEY = 'sotransco.metricas.referencia';
function cargarReferencia() {
  try {
    const r = JSON.parse(sessionStorage.getItem(REFERENCIA_KEY) || 'null');
    if (!r?.consulta || !Array.isArray(r.datos?.porRamal) || r.datos.versionContrato !== 1)
      return null;
    r.instante = new Date(r.instante);
    return Number.isFinite(r.instante.getTime()) ? r : null;
  } catch {
    return null;
  }
}
const ORIGENES = { SIMULACION: 'Simulación', PRUEBA: 'Pruebas externas', REAL: 'Operación real' };
const FASES = {
  DESEMBARQUE: 'Desembarque',
  ABORDAJE: 'Abordaje',
  INTERCAMBIO: 'Intercambio simultáneo',
};
const numero = (valor) => {
  if (!Number.isFinite(valor)) return 'Sin dato';
  if (valor !== 0 && Math.abs(valor) < 0.0001) return valor.toExponential(3);
  return valor.toLocaleString(getAppConfig().idioma, { maximumFractionDigits: 4 });
};
const ruta = (ramal) => String(ramal).replace(/^RUTA_53/, '53-');
const fechaUTC = (ms) => new Date(ms).toISOString().slice(0, 19);
function inicial() {
  const ahora = Date.now();
  return {
    origen: 'SIMULACION',
    sesionId: '',
    canal: '',
    desdeMin: '0',
    hastaMin: '',
    desdeUTC: fechaUTC(ahora - 3600000),
    hastaUTC: fechaUTC(ahora),
  };
}
function consultaDe(form) {
  if (form.origen === 'SIMULACION') {
    const desde = Number(form.desdeMin),
      hasta = Number(form.hastaMin);
    if (!form.sesionId.trim())
      throw new Error('Carga la sesión actual o escribe el ID de una sesión guardada.');
    if (
      form.desdeMin.trim() === '' ||
      form.hastaMin.trim() === '' ||
      !Number.isFinite(desde) ||
      !Number.isFinite(hasta) ||
      desde < 0 ||
      hasta <= desde
    )
      throw new Error('Indica un intervalo de minutos válido: hasta debe ser mayor que desde.');
    return { origen: form.origen, sesionId: form.sesionId.trim(), desde, hasta };
  }
  if (!form.desdeUTC || !form.hastaUTC) throw new Error('Indica ambas fechas en UTC.');
  const desde = new Date(`${form.desdeUTC}Z`),
    hasta = new Date(`${form.hastaUTC}Z`);
  const duracion = hasta.getTime() - desde.getTime();
  if (
    !Number.isFinite(desde.getTime()) ||
    !Number.isFinite(hasta.getTime()) ||
    desde.getTime() < 0 ||
    duracion <= 0 ||
    duracion > 31 * 86400000
  )
    throw new Error('La ventana debe ser positiva y de hasta 31 días.');
  if (form.origen === 'PRUEBA' && !form.canal.trim())
    throw new Error('Escribe el canal exacto del ensayo, por ejemplo QA01.');
  return {
    origen: form.origen,
    desde: desde.toISOString(),
    hasta: hasta.toISOString(),
    ...(form.origen === 'PRUEBA' ? { canal: form.canal.trim() } : {}),
  };
}
function clave(form) {
  try {
    return JSON.stringify(consultaDe(form));
  } catch {
    return '';
  }
}
async function leer(rutaAPI, signal) {
  const r = await apiFetch(rutaAPI, { signal, cache: 'no-store' });
  const texto = await r.text();
  let datos;
  try {
    datos = texto ? JSON.parse(texto) : null;
  } catch {
    throw new Error(`El servidor devolvió una respuesta ilegible (HTTP ${r.status}).`);
  }
  if (!r.ok) throw new Error(datos?.mensaje || `No se pudo consultar (HTTP ${r.status}).`);
  return datos;
}
function ResumenTiempo({ titulo, resumen, nota }) {
  const muestras = resumen?.muestras;
  return (
    <article className="mt-time-card">
      <h4>{titulo}</h4>
      <strong>
        {Number.isFinite(resumen?.mediaMinutos)
          ? `${numero(resumen.mediaMinutos)} min`
          : 'Sin muestra válida'}
      </strong>
      <p>
        {Number.isFinite(muestras) ? `${numero(muestras)} muestra(s)` : 'Muestras no informadas'}
      </p>
      <dl>
        <div>
          <dt>Varianza muestral</dt>
          <dd>
            {Number.isFinite(resumen?.varianzaMuestral)
              ? `${numero(resumen.varianzaMuestral)} min²`
              : 'Requiere al menos 2 muestras'}
          </dd>
        </div>
        <div>
          <dt>Desviación estándar</dt>
          <dd>
            {Number.isFinite(resumen?.desviacionEstandar)
              ? `${numero(resumen.desviacionEstandar)} min`
              : 'Requiere al menos 2 muestras'}
          </dd>
        </div>
      </dl>
      {nota && <p className="mt-note">{nota}</p>}
    </article>
  );
}
function ResumenIntercambioExterior({ resumen }) {
  const muestras = Number.isFinite(resumen?.muestras) ? numero(resumen.muestras) : 'Sin dato';
  const media = Number.isFinite(resumen?.mediaSegundos)
    ? `${numero(resumen.mediaSegundos)} s`
    : 'Sin muestra válida';
  return (
    <article className="mt-time-card">
      <h4>Intercambio exterior</h4>
      <strong>{media}</strong>
      <p>{muestras} intercambio(s) completo(s)</p>
      <dl>
        <div>
          <dt>Media equivalente</dt>
          <dd>
            {Number.isFinite(resumen?.mediaMinutos)
              ? `${numero(resumen.mediaMinutos)} min`
              : 'Sin muestra'}
          </dd>
        </div>
        <div>
          <dt>Desviación estándar</dt>
          <dd>
            {Number.isFinite(resumen?.desviacionEstandar)
              ? `${numero(resumen.desviacionEstandar * 60)} s`
              : 'Requiere al menos 2 muestras'}
          </dd>
        </div>
      </dl>
      <p className="mt-note">
        Desde INICIO_INTERCAMBIO_EXTERIOR hasta FIN_INTERCAMBIO_EXTERIOR. Se mantiene separado de la
        permanencia en terminal.
      </p>
    </article>
  );
}
function Resultados({ resultado, seleccion, onSeleccionar, modificado }) {
  const { datos, consulta, instante } = resultado;
  const filas = datos.porRamal;
  const fila = filas.find((f) => f.ramal === seleccion) || filas[0];
  const periodo =
    consulta.origen === 'SIMULACION'
      ? `Minuto ${numero(consulta.desde)} a ${numero(consulta.hasta)}`
      : `${consulta.desde} → ${consulta.hasta} (UTC)`;
  return (
    <section className="mt-results" aria-labelledby="mt-resultados">
      <header className="mt-result-header">
        <div>
          <p className="mt-eyebrow">Consulta confirmada · {ORIGENES[datos.origen]}</p>
          <h3 id="mt-resultados">{periodo}</h3>
          <p>
            {consulta.origen === 'SIMULACION' ? `Sesión: ${datos.canal}` : `Canal: ${datos.canal}`}
          </p>
          <p>
            Ventana: {numero(datos.duracionMinutos)} min · Consultado a las{' '}
            {fechaHora(instante, true)}
          </p>
        </div>
        <span className="mt-tag">Datos del backend</span>
      </header>
      {modificado && (
        <p className="mt-notice">
          Modificaste los filtros. Estos resultados todavía corresponden a la consulta indicada
          arriba. Pulsa Consultar métricas para actualizarlos.
        </p>
      )}
      <div className="mt-open-summary">
        {[
          ['recorridosAbiertos', 'Recorridos abiertos'],
          ['visitasAbiertas', 'Visitas abiertas'],
          ['fasesAbiertas', 'Fases abiertas'],
        ].map(([campo, label]) => (
          <div key={campo}>
            <strong>{numero(datos[campo])}</strong>
            <span>{label} al corte</span>
          </div>
        ))}
      </div>
      <p className="mt-help">
        Estos conteos describen lo que seguía abierto al límite final de la consulta; no son
        necesariamente la ocupación actual.
      </p>
      {!filas.length ? (
        <div className="mt-empty">
          <h3>No hay registros computables para esta consulta</h3>
          <p>
            Revisa el origen, la sesión o el canal y las fechas. Los eventos DETECCION no generan
            por sí solos recorridos ni muestras de servicio. En simulación, los registros antiguos
            sin el contrato nuevo no se usan para estas métricas.
          </p>
        </div>
      ) : (
        <>
          <div className="mt-table-wrap" role="region" aria-label="Métricas por ruta" tabIndex={0}>
            <table>
              <caption>Resultados por ruta. Selecciona una para ver sus muestras.</caption>
              <thead>
                <tr>
                  <th scope="col">Ruta</th>
                  <th scope="col">Llegadas</th>
                  <th scope="col">Salidas</th>
                  <th scope="col">λ · buses/min</th>
                  <th scope="col">Salidas/min</th>
                  <th scope="col">μ · servicios/min</th>
                  <th scope="col">Visitas completas</th>
                  <th scope="col">Intercambio exterior</th>
                </tr>
              </thead>
              <tbody>
                {filas.map((f) => (
                  <tr key={f.ramal} data-selected={f.ramal === fila.ramal}>
                    <th scope="row">
                      <button
                        type="button"
                        aria-pressed={f.ramal === fila.ramal}
                        onClick={() => onSeleccionar(f.ramal)}
                      >
                        {ruta(f.ramal)}
                      </button>
                    </th>
                    <td>{numero(f.llegadas)}</td>
                    <td>{numero(f.despachos)}</td>
                    <td>{numero(f.lambda)}</td>
                    <td>{numero(f.tasaSalidas)}</td>
                    <td>{Number.isFinite(f.muServicio) ? numero(f.muServicio) : 'Sin muestra'}</td>
                    <td>{numero(f.servicioEnPosicion?.muestras)}</td>
                    <td>
                      {Number.isFinite(f.intercambioExterior?.mediaSegundos)
                        ? `${numero(f.intercambioExterior.mediaSegundos)} s (${numero(f.intercambioExterior.muestras)})`
                        : 'Sin muestra'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <section className="mt-detail" aria-labelledby="mt-ruta-titulo">
            <div className="mt-section-heading">
              <div>
                <p className="mt-eyebrow">Detalle de la ruta</p>
                <h3 id="mt-ruta-titulo">{ruta(fila.ramal)}</h3>
              </div>
              <p>Las muestras dependen del cierre de cada intervalo.</p>
            </div>
            <div className="mt-rate-grid">
              <article>
                <h4>Tasa de llegada · λ</h4>
                <strong>{numero(fila.lambda)}</strong>
                <span>buses/min</span>
                <p>
                  {numero(fila.llegadas)} llegadas / {numero(datos.duracionMinutos)} minutos.
                </p>
              </article>
              <article>
                <h4>Tasa de salidas</h4>
                <strong>{numero(fila.tasaSalidas)}</strong>
                <span>salidas/min</span>
                <p>
                  {numero(fila.despachos)} salidas / {numero(datos.duracionMinutos)} minutos.
                </p>
              </article>
              <article>
                <h4>Tasa de servicio · μ</h4>
                <strong>
                  {Number.isFinite(fila.muServicio) ? numero(fila.muServicio) : 'Sin muestra'}
                </strong>
                <span>servicios/min por posición observada</span>
                <p>Inversa de la duración media de las visitas completas a una posición.</p>
              </article>
            </div>
            <div className="mt-time-grid">
              <ResumenTiempo
                titulo="Permanencia en posición"
                resumen={fila.servicioEnPosicion}
                nota="Desde asignación/entrada hasta liberación/salida. Incluye el tiempo que conserva el andén aun después de atender pasajeros."
              />
              <ResumenTiempo
                titulo="Espera en cola por recorrido"
                resumen={fila.esperaEnColaPorRecorrido}
                nota="Espera acumulada de recorridos terminados. En datos externos solo se cuenta si la espera fue registrada explícitamente."
              />
              <ResumenTiempo
                titulo="Descanso por recorrido"
                resumen={fila.descansoPorRecorrido}
                nota="Se informa separado de la espera en cola y del uso del andén."
              />
              <ResumenTiempo
                titulo="Permanencia en el sistema"
                resumen={fila.permanenciaSistema}
                nota="Desde la llegada hasta la salida del recorrido completo."
              />
              <ResumenIntercambioExterior resumen={fila.intercambioExterior} />
            </div>
            <h4 className="mt-subheading">Fases de atención a pasajeros</h4>
            <div className="mt-time-grid">
              {Object.entries(FASES).map(([id, label]) => (
                <ResumenTiempo
                  key={id}
                  titulo={label}
                  resumen={
                    fila.fasesDePasajeros?.[id] || {
                      muestras: 0,
                      mediaMinutos: null,
                      varianzaMuestral: null,
                      desviacionEstandar: null,
                    }
                  }
                />
              ))}
            </div>
            <div className="mt-quality">
              <h4>Calidad de las muestras de esta ruta</h4>
              <p>
                Intervalos incompletos registrados:{' '}
                <strong>{numero(fila.intervalosIncompletos)}</strong>.
              </p>
              <p>
                Visitas con duración no positiva excluidas:{' '}
                <strong>{numero(fila.duracionesNoPositivasExcluidas)}</strong>.
              </p>
              <p>
                Estos contadores y los intervalos aún abiertos se informan por separado. No se
                transforman en duraciones de cero.
              </p>
            </div>
          </section>
        </>
      )}
      <details className="mt-method">
        <summary>Cómo interpretar los resultados</summary>
        <ul>
          <li>
            La ventana incluye el inicio y excluye el final: [desde, hasta). Un cierre exactamente
            en “hasta” queda fuera.
          </li>
          <li>
            Las muestras completas entran según su instante de cierre. El comienzo puede ser
            anterior a “desde”; no se recorta artificialmente su duración.
          </li>
          <li>
            μ es la inversa de la permanencia media en posición; la tasa de salidas cuenta salidas
            del sistema. No son el mismo indicador.
          </li>
          <li>
            Una unidad que libera un andén para descansar y vuelve después genera dos visitas. Su
            descanso fuera del andén no se suma como ocupación continua.
          </li>
          <li>
            “Sin muestra” no equivale a cero. La varianza y la desviación muestrales necesitan al
            menos dos observaciones válidas.
          </li>
          <li>
            ρ no se estima por ruta en este contrato: los recursos son compartidos. No se muestra un
            porcentaje de eficiencia ni se diagnostica estabilidad a partir de estas tasas.
          </li>
        </ul>
        <h4>Metodología devuelta por el servidor</h4>
        <dl>
          {Object.entries(datos.metodologia || {}).map(([k, v]) => (
            <div key={k}>
              <dt>{k}</dt>
              <dd>{String(v)}</dd>
            </div>
          ))}
        </dl>
      </details>
    </section>
  );
}

function Comparacion({ base, candidato }) {
  if (!base || !candidato) return null;
  const a = base.datos,
    b = candidato.datos;
  const mismoOrigen = a.origen === b.origen;
  const mismaDuracion = Math.abs(a.duracionMinutos - b.duracionMinutos) < 0.000001;
  const indicadores = [
    ['Espera en cola', 'esperaEnColaPorRecorrido'],
    ['Permanencia en posición', 'servicioEnPosicion'],
    ['Permanencia en el sistema', 'permanenciaSistema'],
    ['Descanso', 'descansoPorRecorrido'],
  ];
  const rutas = [...new Set([...a.porRamal, ...b.porRamal].map((f) => f.ramal))];
  function diferencia(x, y) {
    if (!Number.isFinite(x) || !Number.isFinite(y)) return 'Sin muestras comparables';
    const delta = y - x;
    return `${delta > 0 ? '+' : ''}${numero(delta)} min${x > 0 ? ` (${delta > 0 ? '+' : ''}${numero((delta / x) * 100)} %)` : ' · referencia cero: sin porcentaje'}`;
  }
  return (
    <section className="mt-comparison">
      <p className="mt-eyebrow">Evaluación de políticas</p>
      <h3>Referencia frente a alternativa</h3>
      <p className="mt-help">
        Referencia: {ORIGENES[a.origen]} · {a.canal}. Alternativa: {ORIGENES[b.origen]} · {b.canal}.
      </p>
      {!mismoOrigen || !mismaDuracion ? (
        <p className="mt-notice">
          Las fuentes o duraciones son distintas. Se muestran como referencia descriptiva; no se
          calcula una diferencia de política.
        </p>
      ) : null}
      {rutas.map((id) => {
        const ra = a.porRamal.find((r) => r.ramal === id),
          rb = b.porRamal.find((r) => r.ramal === id);
        if (!ra || !rb)
          return (
            <p key={id} className="mt-help">
              {ruta(id)}: falta esta ruta en una de las consultas.
            </p>
          );
        const cargaIgual = ra.llegadas === rb.llegadas;
        const comparable = mismoOrigen && mismaDuracion && cargaIgual;
        const filas = [
          ...indicadores.map(([nombre, key]) => [nombre, ra[key], rb[key]]),
          ['Abordaje', ra.fasesDePasajeros?.ABORDAJE, rb.fasesDePasajeros?.ABORDAJE],
          ['Desembarque', ra.fasesDePasajeros?.DESEMBARQUE, rb.fasesDePasajeros?.DESEMBARQUE],
          [
            'Intercambio simultáneo',
            ra.fasesDePasajeros?.INTERCAMBIO,
            rb.fasesDePasajeros?.INTERCAMBIO,
          ],
        ];
        return (
          <div key={id} className="mt-comparison-route">
            <h4>{ruta(id)}</h4>
            <p className="mt-help">
              Llegadas: {numero(ra.llegadas)} / {numero(rb.llegadas)}. Salidas:{' '}
              {numero(ra.despachos)} / {numero(rb.despachos)} (referencia / alternativa).
            </p>
            {!cargaIgual && (
              <p className="mt-notice">
                El número de llegadas difiere. Repite el ensayo con la misma carga antes de evaluar
                la política.
              </p>
            )}
            <div
              className="mt-table-wrap"
              role="region"
              aria-label={`Comparación de ${ruta(id)}`}
              tabIndex={0}
            >
              <table>
                <thead>
                  <tr>
                    <th scope="col">Indicador</th>
                    <th scope="col">Referencia · media (n)</th>
                    <th scope="col">Alternativa · media (n)</th>
                    <th scope="col">Cambio observado</th>
                  </tr>
                </thead>
                <tbody>
                  {filas.map(([nombre, x, y]) => (
                    <tr key={nombre}>
                      <th scope="row">{nombre}</th>
                      <td>
                        {Number.isFinite(x?.mediaMinutos)
                          ? `${numero(x.mediaMinutos)} min (${numero(x.muestras)})`
                          : 'Sin muestra'}
                      </td>
                      <td>
                        {Number.isFinite(y?.mediaMinutos)
                          ? `${numero(y.mediaMinutos)} min (${numero(y.muestras)})`
                          : 'Sin muestra'}
                      </td>
                      <td>
                        {comparable
                          ? diferencia(x?.mediaMinutos, y?.mediaMinutos)
                          : 'No comparable en este ensayo'}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        );
      })}
      <p className="mt-help">
        Una diferencia negativa indica menos minutos, pero no siempre representa una mejora: reducir
        descanso o abordaje no es por sí mismo un objetivo. La evaluación debe priorizar espera y
        cumplimiento del servicio, respetando restricciones operativas. Igual número de llegadas no
        garantiza iguales horarios, pasajeros ni condiciones.
      </p>
      <p className="mt-help">
        Esta comparación no prueba causalidad ni significancia estadística y no declara una política
        óptima. Requiere ensayos controlados repetidos y revisión de muestras incompletas y
        abiertas.
      </p>
    </section>
  );
}

function descargarEvidencia(resultado, base) {
  const limpiar = (r) =>
    r
      ? {
          consulta: r.consulta,
          consultadoEn: r.instante.toISOString(),
          parametrosSesion: r.parametrosSesion || null,
          respuestaBackend: r.datos,
        }
      : null;
  const contenido = {
    tipo: 'SOTRANSCO_EVALUACION_DESCRIPTIVA',
    version: 1,
    referencia: limpiar(base),
    consulta: limpiar(resultado),
    alcance:
      'Comparación descriptiva. No constituye prueba de causalidad, significancia ni óptimo.',
  };
  const blob = new Blob([JSON.stringify(contenido, null, 2)], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const enlace = document.createElement('a');
  enlace.href = url;
  enlace.download = 'sotransco-evaluacion.json';
  document.body.appendChild(enlace);
  enlace.click();
  enlace.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function StatsModels() {
  // No utiliza los props data/loading legados de App: corresponden al panel real.
  const { entorno, canal } = useDataSource();
  const [form, setForm] = useState(() => ({ ...inicial(), origen: entorno, canal }));
  const [resultado, setResultado] = useState(null);
  const [referencia, setReferencia] = useState(cargarReferencia);
  const [seleccion, setSeleccion] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [estadoSesion, setEstadoSesion] = useState(null);
  const [notaSesion, setNotaSesion] = useState('');
  const vivo = useRef(false);
  const solicitud = useRef(null);
  const secuencia = useRef(0);
  const lock = useRef(false);
  useEffect(() => {
    vivo.current = true;
    return () => {
      vivo.current = false;
      ++secuencia.current;
      solicitud.current?.abort();
    };
  }, []);
  function conservarReferencia(valor) {
    try {
      if (valor) sessionStorage.setItem(REFERENCIA_KEY, JSON.stringify(valor));
      else sessionStorage.removeItem(REFERENCIA_KEY);
      setReferencia(valor);
    } catch {
      setError(
        'No se pudo guardar la referencia en esta pestaña. Descarga la evidencia JSON antes de salir.',
      );
    }
  }
  function cambiar(campo, valor) {
    setForm((f) => ({ ...f, [campo]: valor }));
    setError('');
  }
  async function ejecutar(trabajo) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError('');
    const turno = ++secuencia.current;
    const controller = new AbortController();
    solicitud.current = controller;
    let agotado = false;
    const timeout = setTimeout(() => {
      agotado = true;
      controller.abort();
    }, 20000);
    const vigente = () => vivo.current && secuencia.current === turno;
    try {
      await trabajo(controller.signal, vigente);
    } catch (e) {
      if (vigente())
        setError(
          agotado
            ? 'La consulta no respondió en 20 segundos. Puedes volver a consultar; no se modificaron datos.'
            : e.message,
        );
    } finally {
      clearTimeout(timeout);
      if (vigente()) {
        lock.current = false;
        solicitud.current = null;
        setBusy(false);
      }
    }
  }
  function cargarSesion() {
    ejecutar(async (signal, vigente) => {
      const estado = await leer('/api/simulacion/estado', signal);
      if (!estado?.sesionId || !Number.isFinite(estado.tiempoActual))
        throw new Error('No se pudo interpretar la sesión actual.');
      if (!vigente()) return;
      setEstadoSesion(estado);
      setForm((f) => ({
        ...f,
        sesionId: estado.sesionId,
        desdeMin: '0',
        hastaMin: String(estado.tiempoActual),
      }));
      setNotaSesion(
        `Sesión cargada al minuto ${numero(estado.tiempoActual)}. El límite final no se actualiza automáticamente.`,
      );
    });
  }
  function consultar(e) {
    e.preventDefault();
    let consulta;
    try {
      consulta = consultaDe(form);
    } catch (e) {
      setError(e.message);
      return;
    }
    ejecutar(async (signal, vigente) => {
      setResultado(null);
      setSeleccion('');
      let parametrosSesion = null;
      if (consulta.origen === 'SIMULACION') {
        const estado = await leer('/api/simulacion/estado', signal);
        if (!vigente()) return;
        setEstadoSesion(estado);
        if (consulta.sesionId === estado.sesionId) parametrosSesion = estado.parametros || null;
        if (consulta.sesionId === estado.sesionId && consulta.hasta > estado.tiempoActual)
          throw new Error('El final del intervalo supera el reloj de la sesión actual.');
      }
      const { origen, ...parametros } = consulta;
      const endpoint = { SIMULACION: 'simulacion', PRUEBA: 'pruebas', REAL: 'real' }[origen];
      const datos = await leer(
        `/api/metricas/${endpoint}?${new URLSearchParams(parametros)}`,
        signal,
      );
      if (
        datos?.versionContrato !== 1 ||
        datos.origen !== origen ||
        !Array.isArray(datos.porRamal) ||
        !Number.isFinite(datos.duracionMinutos) ||
        datos.duracionMinutos <= 0
      )
        throw new Error('El backend devolvió un contrato de métricas no compatible.');
      const canalEsperado =
        origen === 'SIMULACION' ? consulta.sesionId : origen === 'PRUEBA' ? consulta.canal : 'REAL';
      if (datos.canal !== canalEsperado)
        throw new Error('La respuesta no corresponde a la sesión o canal solicitado.');
      if (!vigente()) return;
      setResultado({ datos, consulta, parametrosSesion, instante: new Date() });
      setSeleccion(datos.porRamal[0]?.ramal || '');
    });
  }
  return (
    <div className="mt-screen">
      <header className="mt-heading">
        <p className="mt-eyebrow">Análisis de operación</p>
        <h2>Tiempos y evaluación de políticas</h2>
        <p>
          Analiza llegadas, abordaje y salidas. Compara ensayos para evaluar mejoras en la
          operación.
        </p>
      </header>
      <form className="mt-query" onSubmit={consultar}>
        <fieldset disabled={busy}>
          <legend>Definir consulta</legend>
          <label className="mt-field">
            Origen
            <select value={form.origen} disabled>
              {Object.entries(ORIGENES).map(([id, nombre]) => (
                <option key={id} value={id}>
                  {nombre}
                </option>
              ))}
            </select>
          </label>
          {form.origen === 'SIMULACION' ? (
            <>
              <div className="mt-session">
                <label className="mt-field">
                  ID de sesión
                  <input
                    value={form.sesionId}
                    onChange={(e) => {
                      cambiar('sesionId', e.target.value);
                      setNotaSesion('');
                    }}
                    placeholder="Carga la sesión actual o pega un ID guardado"
                    required
                  />
                </label>
                <button className="mt-btn" type="button" onClick={cargarSesion}>
                  Usar sesión actual
                </button>
              </div>
              <label className="mt-field">
                Desde · minuto simulado
                <input
                  type="number"
                  min="0"
                  step="any"
                  value={form.desdeMin}
                  onChange={(e) => cambiar('desdeMin', e.target.value)}
                  required
                />
              </label>
              <label className="mt-field">
                Hasta · minuto simulado
                <input
                  type="number"
                  min="0"
                  step="any"
                  value={form.hastaMin}
                  onChange={(e) => cambiar('hastaMin', e.target.value)}
                  required
                />
              </label>
              <p className="mt-help mt-full">
                {notaSesion ||
                  'Para incluir un servicio recién cerrado, deja avanzar el reloj más allá del cierre y luego carga el límite actual.'}
                {estadoSesion && form.sesionId !== estadoSesion.sesionId
                  ? ' El ID escrito es distinto de la última sesión actual consultada; se buscará como sesión guardada.'
                  : ''}
              </p>
            </>
          ) : (
            <>
              {form.origen === 'PRUEBA' && (
                <label className="mt-field">
                  Canal del ensayo
                  <input value={form.canal} readOnly placeholder="Ejemplo: QA01" required />
                </label>
              )}
              <label className="mt-field">
                Desde · fecha y hora UTC
                <input
                  type="datetime-local"
                  step="1"
                  value={form.desdeUTC}
                  onChange={(e) => cambiar('desdeUTC', e.target.value)}
                  required
                />
              </label>
              <label className="mt-field">
                Hasta · fecha y hora UTC
                <input
                  type="datetime-local"
                  step="1"
                  value={form.hastaUTC}
                  onChange={(e) => cambiar('hastaUTC', e.target.value)}
                  required
                />
              </label>
              <p className="mt-help mt-full">
                Introduce horas UTC, no la hora local. En El Salvador, 06:00 corresponde a 12:00
                UTC. Máximo 31 días por consulta. Las fechas se envían con zona Z.
              </p>
            </>
          )}
        </fieldset>
        <div className="mt-query-actions">
          <button className="mt-btn mt-primary" disabled={busy}>
            {busy ? 'Consultando…' : 'Consultar métricas'}
          </button>
          <p>Consulta de lectura. No inicia sesiones ni habilita receptores RFID.</p>
        </div>
      </form>
      {error && (
        <p className="mt-notice mt-error" role="alert">
          {error}
        </p>
      )}
      {busy && (
        <p role="status" className="mt-help">
          Esperando respuesta del backend…
        </p>
      )}
      {resultado && (
        <section className="mt-evaluation-tools">
          <h3>Evaluar una alternativa</h3>
          <p className="mt-help">
            Conserva una consulta como referencia y realiza otro ensayo con una política distinta.
            Después consulta sus métricas con la misma duración y carga de llegadas.
          </p>
          <div className="mt-query-actions">
            <button
              className="mt-btn"
              type="button"
              disabled={busy}
              onClick={() => {
                if (!referencia || window.confirm('¿Reemplazar la referencia de comparación?'))
                  conservarReferencia(resultado);
              }}
            >
              Usar consulta como referencia
            </button>
            <button
              className="mt-btn"
              type="button"
              onClick={() => descargarEvidencia(resultado, referencia)}
            >
              Descargar evidencia JSON
            </button>
            {referencia && (
              <button className="mt-btn" type="button" onClick={() => conservarReferencia(null)}>
                Quitar referencia
              </button>
            )}
          </div>
          <p className="mt-help">
            La referencia se conserva en esta pestaña al visitar Settings o el simulador. Se elimina
            al cerrar sesión o la pestaña; descarga la evidencia para conservarla.
          </p>
          {resultado.parametrosSesion && (
            <p className="mt-help">
              Parámetros de la sesión consultada: umbral{' '}
              {numero(resultado.parametrosSesion.umbralDescansoCortoMinutos)} min · salida tras
              llegada {numero(resultado.parametrosSesion.salidaTrasLlegadaMinutos)} min.
            </p>
          )}
          {referencia && (
            <p className="mt-help">
              Referencia guardada: {ORIGENES[referencia.datos.origen]} · {referencia.datos.canal}.{' '}
              {referencia.parametrosSesion
                ? `Umbral: ${numero(referencia.parametrosSesion.umbralDescansoCortoMinutos)} min.`
                : 'Parámetros históricos no disponibles.'}
            </p>
          )}
        </section>
      )}
      {referencia && resultado && referencia !== resultado && (
        <Comparacion base={referencia} candidato={resultado} />
      )}
      {resultado ? (
        <Resultados
          resultado={resultado}
          seleccion={seleccion}
          onSeleccionar={setSeleccion}
          modificado={clave(form) !== JSON.stringify(resultado.consulta)}
        />
      ) : (
        !busy && (
          <div className="mt-empty">
            <h3>{error ? 'La consulta no se completó' : 'Selecciona un período para comenzar'}</h3>
            <p>
              {error
                ? 'Revisa los filtros o vuelve a consultar cuando el servicio esté disponible.'
                : 'En simulación puedes cargar la sesión actual. Para comprobar un ensayo externo, selecciona su canal y las fechas de sus eventos.'}
            </p>
          </div>
        )
      )}
    </div>
  );
}
