import { Bus, ShieldAlert, CheckCircle, Percent } from 'lucide-react';

export function BayControl({ bahias, loading }) {
  const bahiasFiltradas = (bahias ?? []).filter((b) => ['IDA', 'REGRESO'].includes(b.grupo));
  const completo = bahiasFiltradas.length > 0 && bahiasFiltradas.every((b) => b.confirmado);
  const andenesOcupados = bahiasFiltradas.reduce((n, b) => n + b.ocupacion, 0);
  const totalAndenes = bahiasFiltradas.reduce((n, b) => n + b.capacidad, 0);
  const tasaOcupacion =
    completo && totalAndenes ? ((andenesOcupados / totalAndenes) * 100).toFixed(1) : null;

  return (
    <div className="space-y-6 animate-fade-in">
      {/* 1. MÓDULO DE KPIs RESUMIDOS (Mobile-First) */}
      <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
        <div className="bg-card border border-border p-5 rounded-xl flex items-center justify-between shadow-none">
          <div>
            <span className="text-xs font-semibold tracking-wide text-muted uppercase">
              Ocupación exterior
            </span>
            <div className="text-2xl font-semibold text-main tabular-nums mt-1">
              {loading
                ? '...'
                : completo
                  ? `${andenesOcupados} / ${totalAndenes}`
                  : 'Sin confirmar'}
            </div>
          </div>
          <div
            className={`p-3 rounded-xl border ${andenesOcupados === totalAndenes ? 'bg-negative-soft text-focus border-negative-border' : 'bg-subtle text-muted border-border'}`}
          >
            <Bus className="h-5 w-5" />
          </div>
        </div>

        <div className="bg-card border border-border p-5 rounded-xl flex items-center justify-between shadow-none">
          <div>
            <span className="text-xs font-semibold tracking-wide text-muted uppercase">
              Saturación de Andén
            </span>
            <div className="text-2xl font-semibold text-main tabular-nums mt-1">
              {loading ? '...' : tasaOcupacion !== null ? `${tasaOcupacion}%` : 'Sin confirmar'}
            </div>
          </div>
          <div className="p-3 bg-subtle text-warning border border-border rounded-xl">
            <Percent className="h-5 w-5" />
          </div>
        </div>
      </div>

      {/* 2. LISTADO DETALLADO DE ADMINISTRACIÓN */}
      <div className="bg-card border border-border rounded-xl p-4 md:p-6 shadow-none">
        <div className="pb-3 border-b border-border mb-5">
          <h2 className="text-base font-semibold text-main tracking-tight">
            Monitoreo de posiciones exteriores
          </h2>
          <p className="text-xs text-muted mt-0.5">
            Ocupación registrada y calidad de la última observación.
          </p>
        </div>

        <div className="space-y-4">
          {bahiasFiltradas.length === 0 ? (
            <div className="text-muted text-center py-8 font-medium">
              Sin posiciones exteriores en el catálogo.
            </div>
          ) : (
            bahiasFiltradas.map((bahia) => {
              const estaOcupado = bahia.autobus !== null;

              return (
                <div
                  key={bahia.idAnden}
                  className="bg-background border border-border rounded-xl p-4 flex flex-col md:flex-row md:items-center md:justify-between gap-4 transition-all duration-200 hover:border-control"
                >
                  {/* Identificación del Andén */}
                  <div className="flex items-center space-x-3 min-w-0">
                    <div
                      className={`p-2.5 rounded-xl border shrink-0 ${!bahia.confirmado ? 'bg-subtle text-muted border-border' : estaOcupado ? 'bg-negative-soft text-focus border-negative-border' : 'bg-positive-soft text-positive border-positive-border'}`}
                    >
                      {estaOcupado ? (
                        <ShieldAlert className="h-5 w-5" />
                      ) : (
                        <CheckCircle className="h-5 w-5" />
                      )}
                    </div>
                    <div className="min-w-0">
                      <h3 className="text-sm font-semibold text-main tracking-tight">
                        Andén {bahia.idAnden}
                      </h3>
                      <p className="text-xs text-muted mt-0.5 truncate">{bahia.estadoDato}</p>
                    </div>
                  </div>

                  {/* Estado Operativo / Metadatos del Autobús */}
                  <div className="flex flex-col sm:flex-row md:items-center gap-3 md:text-right font-sans text-xs">
                    {estaOcupado ? (
                      <>
                        <div className="bg-background px-3 py-2 rounded-lg border border-border min-w-[140px]">
                          <div className="text-[10px] font-semibold text-muted uppercase tracking-wide">
                            Identificador
                          </div>
                          <div className="text-main font-mono font-semibold mt-0.5 truncate">
                            {bahia.autobus.nombre}
                          </div>
                        </div>
                        <div className="bg-background px-3 py-2 rounded-lg border border-border min-w-[140px]">
                          <div className="text-[10px] font-semibold text-muted uppercase tracking-wide">
                            Métrica de Control
                          </div>
                          <div className="text-warning font-mono font-semibold mt-0.5 truncate">
                            {bahia.autobus.ruta}
                          </div>
                        </div>
                      </>
                    ) : (
                      <span className="text-muted bg-subtle border border-border px-3 py-1.5 rounded-lg font-medium inline-self-start md:inline-block">
                        {bahia.estadoDato}
                      </span>
                    )}
                  </div>
                </div>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
}
