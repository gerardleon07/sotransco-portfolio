// src/components/DetalleTelemetria.jsx
import { useState } from 'react';
import {
  ArrowLeft,
  CheckSquare,
  HourglassIcon,
  Timer,
  Bus,
  ChevronDown,
  ChevronUp,
  Info,
  AlertTriangle,
  HelpCircle,
  Cpu,
  PlayCircle,
  Check,
  FlaskConical,
  Clock,
} from 'lucide-react';

/* ─────────────────────────────────────────────
   Sub-componente: Tarjeta KPI del día
───────────────────────────────────────────── */
function KpiDia({ label, valor, subLabel, icono: Icono }) {
  return (
    <article className="bg-card border border-border rounded-xl p-4 flex flex-col justify-between hover:bg-subtle transition-all">
      <div className="flex items-center justify-between text-muted mb-2">
        <span className="text-xs font-semibold uppercase tracking-wide text-muted">{label}</span>
        {Icono && <Icono className="h-5 w-5" />}
      </div>
      <div className="flex flex-col">
        <span className="text-3xl font-semibold tracking-tight text-main leading-none">
          {valor}
        </span>
        {subLabel && <span className="text-xs text-muted mt-1">{subLabel}</span>}
      </div>
    </article>
  );
}

/* ─────────────────────────────────────────────
   Sub-componente: Barra de comparación por ruta
───────────────────────────────────────────── */
function BarraRuta({ ruta, valor, valorMax, escala }) {
  const pct = valorMax > 0 ? Math.min((valor / valorMax) * 100, 100) : 0;
  return (
    <div className="group cursor-default">
      <div className="flex justify-between items-center mb-1">
        <span className="text-xs font-semibold text-main">{ruta}</span>
        <span className="font-mono text-xs text-muted group-hover:text-focus transition-colors">
          {valor} {escala}
        </span>
      </div>
      <div className="h-6 w-full bg-subtle rounded-md overflow-hidden">
        <div
          className="h-full bg-focus/80 rounded-md transition-all duration-500 group-hover:bg-focus"
          style={{ width: `${pct}%` }}
        />
      </div>
    </div>
  );
}

/* ─────────────────────────────────────────────
   Badge de estado para tarjetas de análisis
───────────────────────────────────────────── */
const ESTADO_HALLAZGO = {
  revision: { clase: 'bg-warning-soft border-warning-border text-warning', icono: AlertTriangle },
  sin_alt: { clase: 'bg-warning-soft border-warning-border text-warning', icono: AlertTriangle },
  insuficiente: { clase: 'bg-subtle border-border text-muted', icono: HelpCircle },
  disponible: { clase: 'bg-positive-soft border-positive-border text-positive', icono: Check },
};

function HallazgoBadge({ estado, texto }) {
  const cfg = ESTADO_HALLAZGO[estado] ?? ESTADO_HALLAZGO.insuficiente;
  const Ic = cfg.icono;
  return (
    <span
      className={`inline-flex items-center gap-1 px-2 py-0.5 rounded border text-xs font-semibold whitespace-nowrap ${cfg.clase}`}
    >
      <Ic className="h-3 w-3" />
      {texto}
    </span>
  );
}

/* ─────────────────────────────────────────────
   Tarjeta de Análisis/Hallazgo
───────────────────────────────────────────── */
function TarjetaHallazgo({ hallazgo }) {
  const [evaluando, setEvaluando] = useState(false);
  const [evaluado, setEvaluado] = useState(false);
  const [expandido, setExpandido] = useState(false);

  function evaluar() {
    if (evaluando || evaluado) return;
    setEvaluando(true);
    setTimeout(() => {
      setEvaluando(false);
      setEvaluado(true);
    }, 700);
  }

  return (
    <article className="bg-card border border-border rounded-xl p-4 flex flex-col gap-4">
      {/* Cabecera */}
      <div className="flex flex-col gap-2">
        <div className="flex items-start justify-between gap-2">
          <div className="flex flex-col">
            <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-focus/10 text-focus font-mono text-xs font-semibold mb-1 w-fit">
              {hallazgo.ruta}
            </span>
            <h3 className="text-sm font-semibold text-main leading-snug">{hallazgo.titulo}</h3>
          </div>
          <HallazgoBadge estado={hallazgo.estado} texto={hallazgo.estadoTexto} />
        </div>

        {/* Métrica principal */}
        <div className="flex items-center gap-2 text-focus font-mono text-xs bg-subtle border border-border px-2 py-1 rounded">
          <Timer className="h-3.5 w-3.5" />
          <span>{hallazgo.metricaTexto}</span>
        </div>

        <p className="text-sm text-muted leading-relaxed">{hallazgo.descripcion}</p>
      </div>

      {/* Botón Evaluar */}
      <button
        onClick={evaluar}
        disabled={evaluando}
        className="w-full inline-flex items-center justify-center gap-2 px-3 py-2 bg-subtle border border-border rounded-lg text-main text-xs font-semibold hover:border-control transition-colors disabled:opacity-60 disabled:cursor-wait"
      >
        {evaluando ? (
          <>
            <div className="h-4 w-4 rounded-full border-2 border-focus border-t-transparent animate-spin" />
            Evaluando alternativas…
          </>
        ) : evaluado ? (
          <>
            <Check className="h-4 w-4 text-positive" />
            Simulación completada
          </>
        ) : (
          <>
            <PlayCircle className="h-4 w-4 text-focus" />
            Evaluar soluciones
          </>
        )}
      </button>

      {/* Panel de resultados (visible al evaluar) */}
      {evaluado && hallazgo.resultado && (
        <div className="flex flex-col gap-3 pt-2 border-t border-border">
          {/* Badge de resultado */}
          <div className="flex items-center justify-between gap-2">
            <HallazgoBadge estado={hallazgo.resultado.tipo} texto={hallazgo.resultado.badgeTexto} />
            <span className="text-[10px] font-mono text-muted uppercase tracking-wide bg-subtle px-2 py-0.5 rounded">
              Estimación analítica validada
            </span>
          </div>

          {/* Detalle de acciones */}
          <div className="flex flex-col gap-2 bg-subtle border border-border p-3 rounded-lg text-xs">
            {hallazgo.resultado.campos?.map((campo, i) => (
              <div key={i}>
                <span className="font-semibold uppercase tracking-wide text-muted text-[10px] block">
                  {campo.label}
                </span>
                <p className={`text-sm ${campo.colorClass ?? 'text-main'}`}>{campo.valor}</p>
              </div>
            ))}
          </div>

          {/* Comparativa colapsable */}
          {hallazgo.resultado.tabla && (
            <div className="border border-border rounded-lg overflow-hidden">
              <button
                onClick={() => setExpandido(!expandido)}
                className="w-full flex items-center justify-between p-2 text-xs text-muted hover:bg-subtle transition-colors"
              >
                <span className="flex items-center gap-1 text-focus font-semibold">
                  {expandido ? (
                    <ChevronUp className="h-4 w-4" />
                  ) : (
                    <ChevronDown className="h-4 w-4" />
                  )}
                  Ver comparación y fundamento
                </span>
                <span className="text-[10px] font-mono">{hallazgo.resultado.tabla.nota}</span>
              </button>
              {expandido && (
                <div className="border-t border-border overflow-x-auto p-2 flex flex-col gap-2">
                  <table className="w-full text-left border-collapse text-[11px]">
                    <thead>
                      <tr className="bg-subtle text-muted font-semibold uppercase text-[10px]">
                        {hallazgo.resultado.tabla.columnas.map((c, i) => (
                          <th key={i} className={`py-1 px-1.5 ${i > 0 ? 'text-right' : ''}`}>
                            {c}
                          </th>
                        ))}
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-border font-mono text-muted">
                      {hallazgo.resultado.tabla.filas.map((fila, i) => (
                        <tr key={i} className={fila.destacada ? 'text-positive font-semibold' : ''}>
                          {fila.celdas.map((celda, j) => (
                            <td
                              key={j}
                              className={`py-1 px-1.5 ${j > 0 ? 'text-right' : 'font-sans'} ${celda.colorClass ?? ''}`}
                            >
                              {celda.valor}
                            </td>
                          ))}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  {hallazgo.resultado.tabla.aclaracion && (
                    <p className="text-[10px] text-muted italic">
                      {hallazgo.resultado.tabla.aclaracion}
                    </p>
                  )}
                </div>
              )}
            </div>
          )}
        </div>
      )}
    </article>
  );
}

/* ─────────────────────────────────────────────
   Componente principal: DetalleTelemetria
───────────────────────────────────────────── */

/**
 * DetalleTelemetria
 *
 * Mapeo de props dinámicas para señales backend:
 *  - titulo               : string
 *  - subtitulo            : string
 *  - rutasFiltro          : Array<{ value: string, label: string }>
 *  - franjasHorarias      : Array<{ value: string, label: string }>
 *  - franjaSeleccionada   : string
 *  - onFranjaChange       : (franja: string) => void
 *  - kpis                 : Record<string, { viajesCompletados, viajesSubLabel, esperaPromedio, esperaSubLabel, retrasoPromedio, retrasoSubLabel, permanencia, permanenciaSubLabel }>
 *  - rutaSeleccionada     : string
 *  - onRutaChange         : (ruta: string) => void
 *  - graficasEspera       : Array<{ ruta: string, valor: number, valorMax: number }>
 *  - graficasViajes       : Array<{ ruta: string, valor: number, valorMax: number }>
 *  - detalleRutas         : Array<{ ruta: string, viajes: string, espera: string, retraso: string, permanencia: string, muestrasValidas: string }>
 *  - atencionRutas        : Array<{ ruta: string, abordaje: string, desembarque: string|null, servicio: string, muestrasAbordaje: number, muestrasDesembarque: number }>
 *  - hallazgos            : Array<HallazgoShape>
 *  - pendientesAlCierre   : number
 *  - onVolver             : () => void
 *  - onAnalizarEnSimulador: (parametros: { ruta: string, franja: string }) => void
 */
export function DetalleTelemetria({
  titulo = 'Operación del día',
  subtitulo = 'Resumen del día · Hora de El Salvador',
  rutasFiltro = [
    { value: 'ALL', label: 'Todas las rutas' },
    { value: '53-A', label: 'Ruta 53-A' },
    { value: '53-D', label: 'Ruta 53-D' },
    { value: '53-E', label: 'Ruta 53-E' },
    { value: '53-G', label: 'Ruta 53-G' },
  ],
  franjasHorarias = [
    { value: 'COMPLETA', label: 'Jornada completa (05:00 - 21:00)' },
    { value: 'PICO_AM', label: 'Pico matutino (06:00 - 09:00)' },
    { value: 'VALLE', label: 'Franja valle (09:00 - 16:00)' },
    { value: 'PICO_PM', label: 'Pico vespertino (16:00 - 19:00)' },
  ],
  franjaSeleccionada: propFranja,
  onFranjaChange,
  kpis = {},
  rutaSeleccionada: propRuta,
  onRutaChange,
  graficasEspera = [],
  graficasViajes = [],
  detalleRutas = [],
  atencionRutas = [],
  hallazgos = [],
  pendientesAlCierre = 0,
  onVolver,
  onAnalizarEnSimulador,
  preparandoLaboratorio = false,
}) {
  // Manejo de estado interno con fallback en caso de uso no controlado
  const [internalRuta, setInternalRuta] = useState('ALL');
  const [internalFranja, setInternalFranja] = useState('COMPLETA');
  const [mostrarAtencion, setMostrarAtencion] = useState(false);
  const [mostrarDefinicion, setMostrarDefinicion] = useState(false);

  const rutaActual = propRuta ?? internalRuta;
  const franjaActual = propFranja ?? internalFranja;

  const handleRutaSelect = (val) => {
    setInternalRuta(val);
    onRutaChange?.(val);
  };

  const handleFranjaSelect = (val) => {
    setInternalFranja(val);
    onFranjaChange?.(val);
  };

  const kpiActivo = kpis[rutaActual] ?? kpis['ALL'] ?? {};
  const rutasVisibles =
    rutaActual === 'ALL' ? detalleRutas : detalleRutas.filter((r) => r.ruta === rutaActual);
  const hallazgosVisibles =
    rutaActual === 'ALL'
      ? hallazgos
      : hallazgos.filter((h) => h.ruta === rutaActual || h.ruta?.startsWith(rutaActual));

  return (
    <div className="w-full max-w-[1600px] mx-auto px-4 md:px-6 py-6 flex flex-col gap-6 animate-fade-in">
      {/* ── Encabezado ── */}
      <header className="flex flex-col gap-3">
        {/* Barra superior de navegación interna */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <button
            onClick={onVolver}
            className="inline-flex items-center gap-1.5 text-muted text-sm font-semibold hover:text-main transition-colors group w-fit cursor-pointer"
          >
            <ArrowLeft className="h-4 w-4 group-hover:-translate-x-0.5 transition-transform" />
            Volver al histórico
          </button>

          {/* Botón directo a puente de simulación */}
          <button
            onClick={() => onAnalizarEnSimulador?.({ ruta: rutaActual, franja: franjaActual })}
            className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-lg bg-brand text-on-brand text-xs font-semibold hover:opacity-90 active:scale-95 transition-all shadow-none cursor-pointer"
            disabled={preparandoLaboratorio}
            title="Copiar el día completo al laboratorio; allí se elegirán rutas y condiciones antes de ejecutar"
          >
            <FlaskConical className="h-4 w-4" />
            {preparandoLaboratorio ? 'Preparando día…' : 'Llevar día al laboratorio'}
          </button>
        </div>

        <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-4">
          <div className="flex flex-col gap-1">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-xl font-semibold text-main tracking-tight">{titulo}</h1>
              <span className="inline-flex items-center px-2 py-0.5 rounded bg-subtle border border-border text-muted text-xs font-semibold uppercase tracking-wide">
                Histórico
              </span>
            </div>
            <p className="text-sm text-muted">{subtitulo}</p>
          </div>

          {/* Controles de filtrado: Ruta y Franja Horaria */}
          <div className="flex flex-wrap items-center gap-3">
            {/* Selector de franja horaria */}
            <div className="relative min-w-[220px]">
              <select
                value={franjaActual}
                onChange={(e) => handleFranjaSelect(e.target.value)}
                className="w-full appearance-none bg-card border border-border text-main text-xs font-semibold py-2 pl-8 pr-8 rounded-xl focus:outline-none focus:border-control transition-colors cursor-pointer"
              >
                {franjasHorarias.map((f) => (
                  <option key={f.value} value={f.value}>
                    {f.label}
                  </option>
                ))}
              </select>
              <Clock className="absolute left-2.5 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
              <ChevronDown className="absolute right-2.5 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
            </div>

            {/* Selector de ruta */}
            <div className="relative min-w-[180px]">
              <select
                value={rutaActual}
                onChange={(e) => handleRutaSelect(e.target.value)}
                className="w-full appearance-none bg-card border border-border text-main text-xs font-semibold py-2 pl-3 pr-8 rounded-xl focus:outline-none focus:border-control transition-colors cursor-pointer"
              >
                {rutasFiltro.map((r) => (
                  <option key={r.value} value={r.value}>
                    {r.label}
                  </option>
                ))}
              </select>
              <ChevronDown className="absolute right-2.5 top-1/2 -translate-y-1/2 h-4 w-4 text-muted pointer-events-none" />
            </div>
          </div>
        </div>
      </header>

      {/* ── Nivel 1: KPIs principales ── */}
      <section
        aria-label="Indicadores del día"
        className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4"
      >
        <KpiDia
          label="Viajes completados"
          valor={kpiActivo.viajesCompletados ?? '—'}
          subLabel={kpiActivo.viajesSubLabel ?? 'Total del día'}
          icono={CheckSquare}
        />
        <KpiDia
          label="Espera promedio"
          valor={kpiActivo.esperaPromedio ?? '—'}
          subLabel={kpiActivo.esperaSubLabel}
          icono={HourglassIcon}
        />
        <KpiDia
          label="Retraso promedio salida"
          valor={kpiActivo.retrasoPromedio ?? '—'}
          subLabel={kpiActivo.retrasoSubLabel}
          icono={Timer}
        />
        <KpiDia
          label="Permanencia promedio"
          valor={kpiActivo.permanencia ?? '—'}
          subLabel={kpiActivo.permanenciaSubLabel}
          icono={Bus}
        />
      </section>

      {/* ── Nivel 2: Gráficas comparativas ── */}
      <section className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {/* Espera por ruta */}
        <div className="bg-card border border-border rounded-xl p-4 flex flex-col">
          <div className="flex items-center justify-between mb-4">
            <div>
              <h2 className="text-sm font-semibold text-main">Espera promedio por ruta</h2>
              <p className="text-xs text-muted">Tiempo estimado de espera en cola antes de andén</p>
            </div>
            <span className="font-mono text-xs text-muted uppercase tracking-wide">
              ESCALA: MIN
            </span>
          </div>
          <div className="flex flex-col gap-3 flex-1 justify-center">
            {graficasEspera.map((g) => (
              <BarraRuta
                key={g.ruta}
                ruta={g.ruta}
                valor={g.valor}
                valorMax={g.valorMax}
                escala="min"
              />
            ))}
          </div>
        </div>

        {/* Viajes por ruta */}
        <div className="bg-card border border-border rounded-xl p-4 flex flex-col">
          <div className="flex items-center justify-between mb-4">
            <div>
              <h2 className="text-sm font-semibold text-main">Viajes completados por ruta</h2>
              <p className="text-xs text-muted">
                Conteo total de frecuencias registradas por terminal
              </p>
            </div>
            <span className="font-mono text-xs text-muted uppercase tracking-wide">
              ESCALA: VIAJES
            </span>
          </div>
          <div className="flex flex-col gap-3 flex-1 justify-center">
            {graficasViajes.map((g) => (
              <BarraRuta
                key={g.ruta}
                ruta={g.ruta}
                valor={g.valor}
                valorMax={g.valorMax}
                escala="viajes"
              />
            ))}
          </div>
        </div>
      </section>

      {/* ── Nivel 3: Tabla detalle por ruta ── */}
      <section className="bg-card border border-border rounded-xl overflow-hidden flex flex-col">
        <div className="p-4 flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold text-main">Detalle por Ruta</h2>
            <p className="text-xs text-muted">
              Desglose de métricas consolidadas por ramal del sistema
            </p>
          </div>
          <button
            onClick={() => setMostrarAtencion(!mostrarAtencion)}
            className="inline-flex items-center gap-1.5 px-3 py-2 bg-subtle border border-border hover:border-control rounded-lg text-main text-xs font-semibold transition-colors cursor-pointer"
          >
            <Timer className="h-4 w-4" />
            Ver tiempos de atención
            {mostrarAtencion ? (
              <ChevronUp className="h-4 w-4" />
            ) : (
              <ChevronDown className="h-4 w-4" />
            )}
          </button>
        </div>

        {/* Tabla principal */}
        <div className="overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="bg-subtle/60 text-muted text-xs font-semibold uppercase tracking-wide border-b border-border">
                <th className="py-3 px-4">Ruta</th>
                <th className="py-3 px-4 text-right">Viajes completados</th>
                <th className="py-3 px-4 text-right">Espera promedio</th>
                <th className="py-3 px-4 text-right">Retraso salida</th>
                <th className="py-3 px-4 text-right">Permanencia</th>
                <th className="py-3 px-4 text-right">Muestras válidas</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border text-sm text-main">
              {rutasVisibles.map((r) => (
                <tr key={r.ruta} className="hover:bg-subtle/60 transition-colors">
                  <td className="py-3 px-4 text-base font-semibold text-focus">{r.ruta}</td>
                  <td className="py-3 px-4 text-right font-mono">{r.viajes}</td>
                  <td className="py-3 px-4 text-right font-mono">{r.espera}</td>
                  <td className="py-3 px-4 text-right font-mono">{r.retraso}</td>
                  <td className="py-3 px-4 text-right font-mono">{r.permanencia}</td>
                  <td className="py-3 px-4 text-right">
                    <span className="inline-flex items-center px-1.5 py-0.5 rounded bg-subtle border border-border font-mono text-xs text-muted">
                      {r.muestrasValidas}
                    </span>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {/* Panel tiempos de atención (acordeón) */}
        {mostrarAtencion && (
          <div className="bg-subtle/50 border-t border-border p-4 flex flex-col gap-3">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 text-focus">
                <Cpu className="h-5 w-5" />
                <span className="text-sm font-semibold text-main">
                  Tiempos de Atención por Posición
                </span>
              </div>
              <span className="text-xs text-muted">Fases en andén y desembarque</span>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-xs">
                <thead>
                  <tr className="bg-subtle text-muted font-semibold uppercase tracking-wide">
                    <th className="py-2 px-3">Ruta</th>
                    <th className="py-2 px-3 text-right">Abordaje prom.</th>
                    <th className="py-2 px-3 text-right">Desembarque prom.</th>
                    <th className="py-2 px-3 text-right">Servicio en posición</th>
                    <th className="py-2 px-3 text-right">M. abordaje</th>
                    <th className="py-2 px-3 text-right">M. desembarque</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border font-mono text-main">
                  {atencionRutas.map((r) => (
                    <tr key={r.ruta} className="hover:bg-subtle/40">
                      <td className="py-2 px-3 text-focus font-semibold font-sans">{r.ruta}</td>
                      <td className="py-2 px-3 text-right">{r.abordaje}</td>
                      <td
                        className={`py-2 px-3 text-right ${r.desembarque === null ? 'text-muted italic' : ''}`}
                      >
                        {r.desembarque ?? 'Sin datos suficientes'}
                      </td>
                      <td className="py-2 px-3 text-right">{r.servicio}</td>
                      <td className="py-2 px-3 text-right text-muted">{r.muestrasAbordaje}</td>
                      <td
                        className={`py-2 px-3 text-right ${r.muestrasDesembarque < 10 ? 'text-warning' : 'text-muted'}`}
                      >
                        {r.muestrasDesembarque}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <div className="flex items-start gap-1.5 p-2 bg-card border border-border rounded-lg text-xs text-muted">
              <Info className="h-4 w-4 shrink-0 mt-0.5 text-muted" />
              <span>
                Aclaración metodológica: Las fases de abordaje, descenso y maniobra pueden solaparse
                operativamente según la posición asignada; su suma no constituye un equivalente
                directo de la permanencia total registrada.
              </span>
            </div>
          </div>
        )}
      </section>

      {/* ── Nivel 4: Cómo interpretar los datos (colapsable) ── */}
      <section className="bg-card border border-border rounded-xl overflow-hidden">
        <button
          onClick={() => setMostrarDefinicion(!mostrarDefinicion)}
          className="w-full p-4 flex items-center justify-between text-left hover:bg-subtle/50 transition-colors cursor-pointer"
        >
          <div className="flex items-center gap-2">
            <HelpCircle className="h-5 w-5 text-muted" />
            <span className="text-sm font-semibold text-main">Cómo interpretar estos datos</span>
          </div>
          <div className="flex items-center gap-2">
            <span className="font-mono text-xs text-muted">
              {pendientesAlCierre} recorridos pendientes al cierre
            </span>
            {mostrarDefinicion ? (
              <ChevronUp className="h-5 w-5 text-muted" />
            ) : (
              <ChevronDown className="h-5 w-5 text-muted" />
            )}
          </div>
        </button>
        {mostrarDefinicion && (
          <div className="px-4 pb-4 pt-1 border-t border-border">
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4 bg-subtle border border-border p-4 rounded-xl">
              {[
                {
                  label: 'Espera en cola',
                  desc: 'Tiempo cronometrado que una unidad permanece en patio o cola previa a la asignación de andén operativo.',
                },
                {
                  label: 'Retraso de salida',
                  desc: 'Diferencia neta respecto a la tabla horaria programada en el plan de despacho de la terminal.',
                },
                {
                  label: 'Permanencia total',
                  desc: 'Ventana temporal completa desde el reconocimiento RFID de entrada hasta la validación del pórtico de salida.',
                },
              ].map((def) => (
                <div key={def.label} className="flex flex-col gap-1">
                  <span className="text-xs font-semibold text-main">{def.label}</span>
                  <p className="text-xs text-muted">{def.desc}</p>
                </div>
              ))}
              <div className="flex flex-col gap-1 md:col-span-2 lg:col-span-3 pt-1 border-t border-border">
                <p className="text-xs text-muted">
                  * Nota de consistencia metodológica: Los indicadores pueden registrar
                  solapamientos operacionales; no deben sumarse linealmente como "tiempo perdido".
                  Los recorridos incompletos por contingencia de sensor se procesan de forma
                  segregada y no sesgan los promedios reportados.
                </p>
              </div>
            </div>
          </div>
        )}
      </section>

      {/* ── Nivel 5: Diagnóstico y Recomendaciones Observadas ── */}
      {hallazgos.length > 0 && (
        <section
          aria-label="Análisis del día"
          className="bg-card border border-border rounded-xl p-4 flex flex-col gap-4"
        >
          <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 border-b border-border pb-3">
            <div className="flex items-center gap-2">
              <Cpu className="h-6 w-6 text-focus" />
              <div>
                <h2 className="text-sm font-semibold text-main">Diagnóstico y Hallazgos del Día</h2>
                <p className="text-xs text-muted">
                  Revisa las anomalías observadas y contrasta hipótesis analíticas
                </p>
              </div>
            </div>
            <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded bg-subtle border border-border text-muted font-mono text-xs">
              <Cpu className="h-3 w-3 text-positive" />
              Diagnóstico sin simular (Datos observados)
            </span>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
            {hallazgosVisibles.map((h, i) => (
              <TarjetaHallazgo key={h.ruta ?? i} hallazgo={h} />
            ))}
          </div>
        </section>
      )}
    </div>
  );
}
