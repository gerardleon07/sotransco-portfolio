import { Bus, MapPin } from 'lucide-react';
import { fechaHora } from '../../utils/formatoRegional.js';

const RUTAS = ['53A', '53C', '53D', '53E', '53G', '53J', '53K'];

function tiempo(valor) {
  return Number.isFinite(Number(valor)) && Number(valor) > 0
    ? `${Number(valor).toFixed(1)} min`
    : 'Sin muestras';
}

function estadoClase(estado) {
  return estado === 'ACTIVA'
    ? 'bg-positive-soft text-positive border-positive-border'
    : 'bg-subtle text-muted border-border';
}

function estadoRuta(estado) {
  return estado === 'ACTIVA'
    ? 'Con operación'
    : estado === 'FUERA'
      ? 'Fuera de terminal'
      : 'Sin unidad';
}

export function RouteCards({ rutas = [] }) {
  const porRuta = new Map(rutas.map((ruta) => [ruta.ruta, ruta]));
  const tarjetas = RUTAS.map(
    (ruta) =>
      porRuta.get(ruta) || {
        ruta,
        destino: 'Sin catálogo',
        estado: 'SIN_UNIDAD',
        unidades: [],
      },
  );

  return (
    <section
      className="bg-card border border-border rounded-xl p-4 md:p-6"
      aria-labelledby="rutas-vivo"
    >
      <div className="pb-3 border-b border-border mb-4">
        <h2 id="rutas-vivo" className="text-base font-semibold text-main tracking-tight">
          Estado de rutas en tiempo real
        </h2>
        <p className="text-xs text-muted mt-1">
          Unidad asignada, posición y última transición RFID aplicada.
        </p>
      </div>
      <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
        {tarjetas.map((ruta) => (
          <article key={ruta.ruta} className="rounded-xl border border-border p-4 bg-background">
            <div className="flex items-start justify-between gap-3">
              <div>
                <p className="text-xs font-semibold text-muted uppercase tracking-wide">Ruta</p>
                <h3 className="text-2xl font-semibold text-main">{ruta.ruta}</h3>
                <p className="text-xs text-muted mt-1">{ruta.destino}</p>
              </div>
              <span
                className={`text-xs font-semibold px-2 py-1 rounded-full border ${estadoClase(ruta.estado)}`}
              >
                {estadoRuta(ruta.estado)}
              </span>
            </div>
            {ruta.ruta === '53C' ? (
              <div className="mt-4 space-y-3">
                {['IDA', 'REGRESO'].map((sentido) => {
                  const unidad = (ruta.unidades || [])
                    .filter((u) => u.sentido === sentido)
                    .sort((a, b) => Number(b.ultimaLectura || 0) - Number(a.ultimaLectura || 0))[0];
                  return (
                    <div key={sentido} className="border-t border-border pt-3">
                      <p className="text-xs font-semibold text-muted">{sentido}</p>
                      {unidad ? (
                        <>
                          <div className="flex items-center gap-2 mt-1">
                            <Bus className="h-4 w-4 text-focus shrink-0" />
                            <strong className="text-sm text-main">
                              {unidad.nombre || unidad.placa || unidad.id}
                            </strong>
                          </div>
                          <p className="text-sm text-muted mt-1">{unidad.estado}</p>
                          {unidad.bahia && (
                            <p className="text-xs text-muted">Bahía {unidad.bahia}</p>
                          )}
                          <p className="text-xs text-muted mt-1">
                            Última lectura: {fechaHora(unidad.ultimaLectura)}
                          </p>
                        </>
                      ) : (
                        <p className="text-sm text-muted mt-1">
                          Sin lectura confirmada para este sentido.
                        </p>
                      )}
                    </div>
                  );
                })}
              </div>
            ) : !ruta.unidades?.length ? (
              <p className="text-sm text-muted mt-5">Sin equipo confirmado en este momento.</p>
            ) : (
              <div className="mt-4 space-y-3">
                {ruta.unidades.map((unidad) => (
                  <div key={`${ruta.ruta}-${unidad.id}`} className="border-t border-border pt-3">
                    <div className="flex items-center gap-2">
                      <Bus className="h-4 w-4 text-focus shrink-0" />
                      <strong className="text-sm text-main">
                        {unidad.nombre || unidad.placa || unidad.id}
                      </strong>
                    </div>
                    <div className="flex items-center gap-2 text-sm text-muted mt-2">
                      <MapPin className="h-4 w-4 shrink-0" />
                      <span>{unidad.bahia ? `Bahía ${unidad.bahia}` : unidad.estado}</span>
                    </div>
                    <p className="text-xs text-muted mt-1">{unidad.estado}</p>
                  </div>
                ))}
              </div>
            )}
          </article>
        ))}
      </div>
    </section>
  );
}

export function BahiaMetrics({ metricasBahias = [] }) {
  return (
    <section
      className="bg-card border border-border rounded-xl p-4 md:p-6"
      aria-labelledby="metricas-bahias"
    >
      <div className="pb-3 border-b border-border mb-4">
        <h2 id="metricas-bahias" className="text-base font-semibold text-main tracking-tight">
          Tiempos promedio por bahía
        </h2>
        <p className="text-xs text-muted mt-1">
          Calculados con visitas RFID completas de entrada y salida.
        </p>
      </div>
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="text-left text-xs uppercase tracking-wide text-muted">
            <tr className="border-b border-border">
              <th className="py-2 pr-4">Bahía</th>
              <th className="py-2 pr-4">Promedio en bahía</th>
              <th className="py-2">Visitas completas</th>
            </tr>
          </thead>
          <tbody>
            {metricasBahias.map((metrica) => (
              <tr key={metrica.bahia} className="border-b border-border last:border-0">
                <td className="py-3 pr-4 font-semibold text-main">{metrica.bahia}</td>
                <td className="py-3 pr-4 text-main">{tiempo(metrica.promedioMinutos)}</td>
                <td className="py-3 text-muted">{metrica.visitasCompletas || 0}</td>
              </tr>
            ))}
            {!metricasBahias.length && (
              <tr>
                <td colSpan="3" className="py-4 text-muted">
                  Sin métricas disponibles.
                </td>
              </tr>
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}

export function RouteMonitor({ rutas = [], metricasBahias = [] }) {
  return (
    <>
      <RouteCards rutas={rutas} />
      <BahiaMetrics metricasBahias={metricasBahias} />
    </>
  );
}
