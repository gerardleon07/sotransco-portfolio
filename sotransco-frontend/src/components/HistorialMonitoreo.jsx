// src/components/HistorialMonitoreo.jsx
import {
  Calendar,
  Search,
  History,
  Database,
  ChevronLeft,
  ChevronRight,
  BarChart2,
  Timer,
  Cpu,
} from 'lucide-react';

const CALIDAD_CONFIG = {
  suficiente: {
    dot: 'bg-positive',
    badge: 'bg-positive-soft border border-positive-border text-positive',
  },
  parcial: {
    dot: 'bg-warning',
    badge: 'bg-warning-soft border border-warning-border text-warning',
  },
  insuficiente: { dot: 'bg-muted', badge: 'bg-subtle border border-border text-muted' },
};

function CalidadBadge({ calidad, texto }) {
  const cfg = CALIDAD_CONFIG[calidad] ?? CALIDAD_CONFIG.insuficiente;
  return (
    <span
      className={`inline-flex items-center gap-1.5 px-2 py-0.5 rounded-full text-xs font-semibold ${cfg.badge}`}
    >
      <span className={`w-1.5 h-1.5 rounded-full ${cfg.dot}`} />
      {texto}
    </span>
  );
}

function KpiResumen({ icono: Icono, label, valor, colorValor = 'text-main' }) {
  return (
    <div className="bg-card border border-border rounded-xl p-4 flex items-center justify-between shadow-none">
      <div>
        <span className="block text-xs font-semibold uppercase tracking-wide text-muted">
          {label}
        </span>
        <span className={`font-mono text-sm font-semibold ${colorValor}`}>{valor}</span>
      </div>
      <Icono className="h-6 w-6 text-muted" />
    </div>
  );
}

/**
 * HistorialMonitoreo
 *
 * Props:
 *  - registros       : Array<{ fecha, viajesCompletados, esperaPromedio, retrasoPromedio, calidad, calidadTexto, esMasReciente? }>
 *  - resumen         : { diasAnalizados, volumenTotal, esperaConsolidada, confiabilidadRfid }
 *  - filtroFecha     : string   — texto del rango activo
 *  - paginaActual    : number
 *  - totalPaginas    : number
 *  - cargando        : boolean
 *  - onConsultar     : () => void
 *  - onVerRfid       : () => void
 *  - onVerDia        : (registro) => void
 *  - onPaginaAnterior: () => void
 *  - onPaginaSiguiente: () => void
 */
export function HistorialMonitoreo({
  registros = [],
  resumen = {},
  filtroFecha = '',
  paginaActual = 1,
  totalPaginas = 1,
  cargando = false,
  error = null,
  onConsultar,
  onVerRfid,
  onVerDia,
  onPaginaAnterior,
  onPaginaSiguiente,
  desde = '',
  hasta = '',
  onDesdeChange,
  onHastaChange,
}) {
  return (
    <div className="w-full max-w-[1600px] mx-auto px-4 md:px-6 py-6 flex flex-col gap-6">
      {/* ── Encabezado ── */}
      <div className="flex flex-col lg:flex-row lg:items-end justify-between gap-4">
        <div className="flex flex-col gap-1">
          <div className="flex items-center gap-2">
            <span className="w-2 h-2 rounded-full bg-positive animate-pulse" />
            <span className="text-xs font-semibold uppercase tracking-wide text-muted">
              Terminal Central · Registro Histórico
            </span>
          </div>
          <h1 className="text-xl font-semibold text-main tracking-tight">Histórico de operación</h1>
          <p className="text-sm text-muted max-w-2xl">
            Consulta los resultados registrados en la terminal por día.
          </p>
        </div>

        {/* Barra de filtros */}
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center gap-2 bg-card border border-border px-3 py-2 rounded-xl shadow-none">
            <Calendar className="h-4 w-4 text-muted" />
            <input
              type="date"
              value={desde}
              onChange={(e) => onDesdeChange?.(e.target.value)}
              className="bg-transparent text-sm text-main outline-none"
              aria-label="Fecha inicial"
            />
            <span className="text-muted">–</span>
            <input
              type="date"
              value={hasta}
              onChange={(e) => onHastaChange?.(e.target.value)}
              className="bg-transparent text-sm text-main outline-none"
              aria-label="Fecha final"
            />
          </div>

          <button
            onClick={onConsultar}
            disabled={cargando}
            className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-subtle border border-border text-main text-sm font-semibold hover:border-control transition-all duration-150 active:scale-95 disabled:opacity-50"
          >
            <Search className="h-4 w-4" />
            Consultar
          </button>

          <button
            onClick={onVerRfid}
            className="flex items-center gap-1.5 px-4 py-2 rounded-xl bg-card border border-border text-muted text-sm font-semibold hover:text-main hover:border-control transition-all"
          >
            <History className="h-4 w-4" />
            Ver historial RFID
          </button>
        </div>
      </div>

      {/* ── KPIs de resumen ── */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3">
        <KpiResumen
          icono={Calendar}
          label="Período analizado"
          valor={resumen.diasAnalizados ?? '—'}
        />
        <KpiResumen icono={BarChart2} label="Volumen total" valor={resumen.volumenTotal ?? '—'} />
        <KpiResumen
          icono={Timer}
          label="Espera consolidada"
          valor={resumen.esperaConsolidada ?? '—'}
          colorValor="text-positive"
        />
        <KpiResumen
          icono={Cpu}
          label="Confiabilidad RFID"
          valor={resumen.confiabilidadRfid ?? '—'}
          colorValor="text-focus"
        />
      </div>

      {/* ── Tabla principal ── */}
      <div className="bg-card border border-border rounded-xl overflow-hidden shadow-none flex flex-col">
        {/* Cabecera del panel */}
        <div className="px-4 py-3 bg-subtle border-b border-border flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Database className="h-5 w-5 text-focus" />
            <h2 className="text-base font-semibold text-main">
              Registro Diario de Operación y Telemetría
            </h2>
          </div>
          <span className="text-xs text-muted">
            Filtro activo: Terminal Central · Todas las bahías
          </span>
        </div>

        {/* Tabla */}
        <div className="w-full overflow-x-auto">
          <table className="w-full text-left border-collapse">
            <thead>
              <tr className="bg-subtle/60 text-muted text-xs font-semibold uppercase tracking-wide">
                <th className="py-3 px-4">Fecha</th>
                <th className="py-3 px-4 text-right">Viajes completados</th>
                <th className="py-3 px-4 text-right">Espera promedio</th>
                <th className="py-3 px-4 text-right">Retraso prom. salida</th>
                <th className="py-3 px-4">Calidad de los datos</th>
                <th className="py-3 px-4 text-right">Acción</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border text-sm">
              {cargando ? (
                <tr>
                  <td colSpan={6} className="py-12 text-center text-muted">
                    <div className="flex items-center justify-center gap-2">
                      <div className="h-4 w-4 rounded-full border-2 border-focus border-t-transparent animate-spin" />
                      Consultando registros…
                    </div>
                  </td>
                </tr>
              ) : registros.length === 0 ? (
                <tr>
                  <td colSpan={6} className="py-12 text-center text-muted">
                    No hay registros para el rango seleccionado.
                  </td>
                </tr>
              ) : (
                registros.map((reg, idx) => (
                  <tr
                    key={reg.fecha ?? idx}
                    onClick={() => onVerDia?.(reg)}
                    className={`group cursor-pointer transition-colors duration-150 hover:bg-subtle ${
                      reg.esMasReciente ? 'bg-subtle/40' : ''
                    }`}
                  >
                    {/* Fecha */}
                    <td className="py-4 px-4 whitespace-nowrap">
                      <div className="flex items-center gap-2">
                        {reg.esMasReciente && (
                          <span className="w-2 h-2 rounded-full bg-focus animate-ping" />
                        )}
                        <div className="flex flex-col">
                          <span className="font-mono text-sm font-semibold text-main">
                            {reg.fecha}
                          </span>
                          {reg.esMasReciente && (
                            <span className="text-xs text-focus">
                              Jornada consolidada más reciente
                            </span>
                          )}
                        </div>
                      </div>
                    </td>

                    {/* Viajes */}
                    <td className="py-4 px-4 text-right whitespace-nowrap">
                      <span className="font-mono text-sm font-semibold text-main">
                        {reg.viajesCompletados}
                      </span>
                    </td>

                    {/* Espera */}
                    <td className="py-4 px-4 text-right whitespace-nowrap">
                      <span className="font-mono text-sm text-positive">{reg.esperaPromedio}</span>
                    </td>

                    {/* Retraso */}
                    <td className="py-4 px-4 text-right whitespace-nowrap">
                      <span className="font-mono text-sm text-muted">{reg.retrasoPromedio}</span>
                    </td>

                    {/* Calidad */}
                    <td className="py-4 px-4 whitespace-nowrap">
                      <CalidadBadge calidad={reg.calidad} texto={reg.calidadTexto} />
                    </td>

                    {/* Acción */}
                    <td className="py-4 px-4 text-right whitespace-nowrap">
                      <button
                        onClick={(e) => {
                          e.stopPropagation();
                          onVerDia?.(reg);
                        }}
                        className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-semibold transition-colors ${
                          reg.esMasReciente
                            ? 'bg-brand text-on-brand hover:opacity-90'
                            : 'bg-subtle border border-border text-muted hover:text-main hover:border-control'
                        }`}
                      >
                        Ver día
                        <ChevronRight className="h-3.5 w-3.5" />
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>

        {/* Paginación */}
        <div className="px-4 py-3 bg-card border-t border-border flex flex-col sm:flex-row items-center justify-between gap-3">
          <span className="text-xs text-muted">
            Mostrando página {paginaActual} de {totalPaginas}
          </span>
          <div className="flex items-center gap-1.5">
            <button
              onClick={onPaginaAnterior}
              disabled={paginaActual <= 1 || cargando}
              className="flex items-center gap-1 px-3 py-1.5 rounded-lg bg-subtle border border-border text-muted text-xs font-semibold disabled:opacity-40 disabled:cursor-not-allowed hover:border-control hover:text-main transition-colors"
            >
              <ChevronLeft className="h-4 w-4" />
              Anterior
            </button>
            <span className="w-8 h-8 flex items-center justify-center rounded-lg bg-subtle border border-control text-main font-mono text-xs">
              {paginaActual}
            </span>
            <button
              onClick={onPaginaSiguiente}
              disabled={paginaActual >= totalPaginas || cargando}
              className="flex items-center gap-1 px-3 py-1.5 rounded-lg bg-subtle border border-border text-muted text-xs font-semibold disabled:opacity-40 disabled:cursor-not-allowed hover:border-control hover:text-main transition-colors"
            >
              Siguiente
              <ChevronRight className="h-4 w-4" />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
