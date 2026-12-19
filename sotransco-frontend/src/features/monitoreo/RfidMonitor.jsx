import { fechaHora } from '../../utils/formatoRegional.js';
import { Radio, Clock, Cpu } from 'lucide-react';

export function RfidMonitor({ bitacora }) {
  return (
    <div className="bg-card border border-border rounded-xl p-4 md:p-6 shadow-none flex flex-col h-full animate-fade-in">
      {/* Encabezado descriptivo */}
      <div className="pb-4 border-b border-border mb-6">
        <h2 className="text-lg font-semibold text-main tracking-tight flex items-center gap-2">
          <Radio className="h-5 w-5 text-focus" />
          Registro Histórico Auditado (RFID)
        </h2>
        <p className="text-xs text-muted mt-1">
          Lecturas recibidas con su punto de detección y hora de observación.
        </p>
      </div>

      {/* Lista Mobile-First de Auditoría */}
      <div className="space-y-3 overflow-y-auto pr-1 flex-1 max-h-[600px] scrollbar-thin scrollbar-track-sotransco-dark scrollbar-thumb-sotransco-border">
        {bitacora.length === 0 ? (
          <div className="text-muted text-center py-12 font-medium font-sans">
            No se registran lecturas en la base de datos activa.
          </div>
        ) : (
          bitacora.map((log, index) => {
            // Evaluamos visualmente si el andén pertenece a los externos críticos 53C o 53K
            const esAndenCritico = ['IDA', 'REGRESO'].includes(log.grupo);

            return (
              <div
                key={log.id || index}
                className="p-4 bg-background rounded-xl border border-border flex flex-col sm:flex-row sm:items-center sm:justify-between gap-3 transition-all duration-200 hover:border-control"
              >
                {/* Bloque Izquierdo: Evento y Bus */}
                <div className="flex items-start space-x-3 min-w-0">
                  <div
                    className={`p-2 rounded-lg mt-0.5 shrink-0 ${
                      esAndenCritico
                        ? 'bg-negative-soft text-focus border border-negative-border'
                        : 'bg-subtle text-muted border border-border'
                    }`}
                  >
                    <Cpu className="h-4 w-4" />
                  </div>
                  <div className="min-w-0">
                    <p className="text-sm font-semibold text-main tracking-tight truncate">
                      {log.eventoLogico}
                    </p>
                    <div className="flex flex-wrap gap-x-3 gap-y-1 mt-1 text-xs text-muted font-mono">
                      <span className="bg-background px-1.5 py-0.5 rounded border border-border text-muted">
                        UID: {log.idAutobus}
                      </span>
                      <span
                        className={`px-1.5 py-0.5 rounded border ${
                          esAndenCritico
                            ? 'bg-warning-soft border-warning-border text-warning'
                            : 'bg-subtle border-border text-muted'
                        }`}
                      >
                        Andén: {log.idAnden}
                      </span>
                    </div>
                  </div>
                </div>

                {/* Bloque Derecho: Tiempo de Reloj de Simulación */}
                <div className="flex items-center space-x-2 text-xs font-mono text-muted bg-background sm:bg-transparent p-2 sm:p-0 rounded-lg justify-end shrink-0">
                  <Clock className="h-3.5 w-3.5 text-muted" />
                  <span className="text-muted font-medium">Observado:</span>
                  <span className="text-warning font-semibold">
                    {log.timestamp ? fechaHora(log.timestamp) : 'Sin hora'}
                  </span>
                </div>
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
