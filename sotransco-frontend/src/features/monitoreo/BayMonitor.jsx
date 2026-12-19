import { fechaHora } from '../../utils/formatoRegional.js';
import { Bus } from 'lucide-react';

export function BayMonitor({ bahias }) {
  return (
    <div className="bg-card border border-border rounded-xl p-4 md:p-6 min-w-0">
      <div className="pb-3 border-b border-border mb-4">
        <h2 className="text-base font-semibold text-main tracking-tight">
          Monitor de Bahías en Tiempo Real
        </h2>
      </div>

      {!bahias.length && (
        <p className="py-4 text-muted">Sin posiciones disponibles en el catálogo.</p>
      )}
      {/* Grid de andenes responsivo pero espacioso */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-x-6">
        {[...bahias]
          .sort((a, b) => Number(a.confirmado) - Number(b.confirmado))
          .map((bahia) => (
            <div
              key={bahia.idAnden}
              className="py-4 border-b border-border flex items-center justify-between gap-3 min-w-0"
            >
              <div className="flex flex-col min-w-0 pr-2">
                <span className="text-xs font-semibold text-muted uppercase tracking-wide">
                  Andén {bahia.idAnden}
                </span>
                <span className="text-sm font-semibold text-main break-words mt-1">
                  {bahia.autobus
                    ? `Autobús: ${bahia.autobus.nombre}`
                    : bahia.observado
                      ? 'Sin ocupación registrada'
                      : 'Sin lecturas'}
                </span>
                <span className="text-xs text-muted break-words mt-0.5">
                  {bahia.estadoDato} ·{' '}
                  {bahia.ultimaLectura
                    ? fechaHora(bahia.ultimaLectura, true)
                    : 'Sin última lectura'}
                </span>
              </div>

              {/* Indicador visual de estado tipo semáforo */}
              <div
                className={`p-2.5 rounded-lg shrink-0 ${
                  !bahia.confirmado
                    ? 'bg-subtle text-muted border border-border'
                    : bahia.autobus
                      ? 'bg-negative-soft text-focus border border-negative-border'
                      : 'bg-positive-soft text-positive border border-positive-border'
                }`}
              >
                <Bus className="h-5 w-5" />
              </div>
            </div>
          ))}
      </div>
    </div>
  );
}
