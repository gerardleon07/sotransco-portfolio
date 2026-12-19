import { useEffect, useMemo, useState } from 'react';
import { fechaHora } from '../../utils/formatoRegional.js';
const tiempo = (ms) =>
  `${Math.floor(Math.max(0, ms) / 60000)}:${String(Math.floor(Math.max(0, ms) / 1000) % 60).padStart(2, '0')}`;
export function Estados53C({ eventos, ahora, umbral = 5, seguimiento = false }) {
  const porLector = new Map(),
    inicios = new Map();
  for (const e of eventos
    .slice()
    .sort((a, b) => a.instante_ms - b.instante_ms || (a.orden || 0) - (b.orden || 0))) {
    if (!['INICIO_INTERCAMBIO_EXTERIOR', 'FIN_INTERCAMBIO_EXTERIOR'].includes(e.tipo)) continue;
    const clave = `${e.id_lector}|${e.uid_tag}|${e.recorrido_id}`;
    if (e.tipo === 'INICIO_INTERCAMBIO_EXTERIOR') inicios.set(clave, e.instante_ms);
    const inicio = inicios.get(clave);
    const duracion =
      e.tipo === 'FIN_INTERCAMBIO_EXTERIOR' && Number.isFinite(inicio) && e.instante_ms >= inicio
        ? e.instante_ms - inicio
        : null;
    if (
      !porLector.has(Number(e.id_lector)) ||
      e.instante_ms >= porLector.get(Number(e.id_lector)).instante_ms
    )
      porLector.set(Number(e.id_lector), { ...e, duracion });
  }
  return (
    <div className="flex flex-col gap-3" aria-label="Última lectura 53C por sentido">
      {[
        { lector: 7, sentido: 'IDA' },
        { lector: 8, sentido: 'REGRESO' },
      ].map(({ lector, sentido }) => {
        const e = porLector.get(lector);
        if (!e)
          return (
            <article className="lj-panel" key={lector}>
              <h3>
                53C · {sentido} · Lector {lector}
              </h3>
              <p>Sin lecturas de intercambio en este canal.</p>
            </article>
          );
        const historico = seguimiento && ahora - e.instante_ms > 86400000;
        const activo = e.tipo === 'INICIO_INTERCAMBIO_EXTERIOR';
        const elapsed = Math.max(0, ahora - e.instante_ms),
          alerta = !historico && !activo && elapsed >= umbral * 60000;
        return (
          <article className="lj-panel" key={lector}>
            <h3>
              53C · {sentido} · Lector {lector}
            </h3>
            <p>
              {activo
                ? 'Intercambio exterior en curso'
                : 'Intercambio finalizado · sin siguiente inicio observado'}
            </p>
            <strong>
              {historico
                ? 'Registro histórico · usa la reproducción del laboratorio'
                : tiempo(elapsed)}
            </strong>
            <p>
              {e.codigo_bus_snapshot || e.uid_tag} · {fechaHora(e.instante_ms)}
            </p>
            {!historico && activo && elapsed > 60000 && (
              <p role="status" className="text-warning">
                Bloqueo en curso mayor de 60 segundos: supera la meta experimental. Tiempo estimado
                desde el último inicio observado.
              </p>
            )}
            {!activo && e.duracion !== null && (
              <p>
                Último intercambio:{' '}
                {(e.duracion / 1000).toLocaleString('es-SV', { maximumFractionDigits: 3 })} s ·{' '}
                {e.duracion > 60000
                  ? 'Alerta: superó la meta de bloqueo de 60 s'
                  : 'Dentro de la meta de bloqueo de 60 s'}
              </p>
            )}
            {alerta && (
              <p role="status" className="text-warning">
                Indicador secundario: se alcanzó el intervalo de {umbral} minutos sin otro inicio
                observado. Esta alerta no mide bloqueo del tráfico.
              </p>
            )}
          </article>
        );
      })}
    </div>
  );
}
export function ReproduccionJornada({ caso, umbral = 5 }) {
  const eventos = useMemo(
    () =>
      caso.snapshot.lecturas
        .filter((e) => e.aplicada && e.ramal_snapshot === 'RUTA_53C')
        .slice()
        .sort((a, b) => a.instante_ms - b.instante_ms || a.orden - b.orden),
    [caso],
  );
  const [ms, setMs] = useState(0),
    [activo, setActivo] = useState(false),
    [velocidad, setVelocidad] = useState(1);
  const duracion = eventos.length ? eventos.at(-1).instante_ms - eventos[0].instante_ms : 0;
  const terminado = ms >= duracion;
  useEffect(() => {
    if (!activo || terminado) return;
    let anterior = performance.now();
    const id = setInterval(() => {
      const t = performance.now(),
        delta = (t - anterior) * velocidad;
      anterior = t;
      setMs((v) => Math.min(duracion, v + delta));
    }, 100);
    return () => clearInterval(id);
  }, [activo, velocidad, duracion, terminado]);
  const ahora = (eventos[0]?.instante_ms || 0) + ms;
  const visibles = eventos.filter((e) => e.instante_ms <= ahora);
  return (
    <section className="lj-panel lj-stack">
      <h2>Reproducir la jornada 53C</h2>
      <p>
        Velocidad 1×: un segundo del archivo tarda un segundo en pantalla. Se conservan los
        intervalos del CSV; no se envían nuevas lecturas. El archivo identifica intercambio
        exterior, sin distinguir desembarque y abordaje.
      </p>
      <div className="lj-actions">
        <button disabled={!eventos.length || ms >= duracion} onClick={() => setActivo((v) => !v)}>
          {activo && ms < duracion ? 'Pausar' : 'Reproducir'}
        </button>
        <button
          onClick={() => {
            setActivo(false);
            setMs(0);
          }}
        >
          Reiniciar
        </button>
        <label>
          Velocidad
          <select value={velocidad} onChange={(e) => setVelocidad(Number(e.target.value))}>
            <option value={1}>1× · tiempo del archivo</option>
            <option value={10}>10×</option>
            <option value={60}>60×</option>
          </select>
        </label>
        <span>
          {tiempo(ms)} / {tiempo(duracion)} · {visibles.length} / {eventos.length} lecturas
        </span>
      </div>
      <Estados53C eventos={visibles} ahora={ahora} umbral={umbral} />
      {ms >= duracion && eventos.length > 0 && (
        <p role="status">
          Fin del archivo. No se prolonga la última espera más allá de la evidencia.
        </p>
      )}
    </section>
  );
}
