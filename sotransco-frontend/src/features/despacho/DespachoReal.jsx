import { fechaHora } from '../../utils/formatoRegional.js';
import { useEffect, useRef, useState } from 'react';
import { apiJSON } from '../../api/http.js';

export function DespachoReal({ usuario }) {
  const clave = `sotransco.orden-pendiente.${usuario.username}`;
  const [datos, setDatos] = useState(null);
  const [error, setError] = useState('');
  const [seleccion, setSeleccion] = useState('');
  const [accion, setAccion] = useState('REASIGNAR');
  const [destino, setDestino] = useState('');
  const [motivo, setMotivo] = useState('');
  const [enviando, setEnviando] = useState(false);
  const [resultado, setResultado] = useState(null);
  const [pendiente, setPendiente] = useState(() => {
    try {
      return JSON.parse(sessionStorage.getItem(clave));
    } catch {
      return null;
    }
  });
  const [revision, setRevision] = useState(0);
  const bloqueo = useRef(false);
  const detalle = useRef(null);
  useEffect(() => {
    let vigente = true,
      timer;
    async function consultar() {
      try {
        const r = await apiJSON('/api/despacho');
        if (vigente) {
          setDatos(r);
          setError('');
        }
      } catch (e) {
        if (vigente) setError(e.message);
      } finally {
        if (vigente) timer = setTimeout(consultar, document.hidden ? 10000 : 3000);
      }
    }
    consultar();
    return () => {
      vigente = false;
      clearTimeout(timer);
    };
  }, [revision]);
  const unidad = datos?.unidades.find((u) => u.id === seleccion);
  const administrador = usuario.rol === 'ROLE_ADMIN';
  const ordenes = datos?.ordenes ?? [];
  const pendienteServidor =
    unidad && ordenes.find((o) => o.bus_id === unidad.interno && o.estado === 'PENDIENTE');
  const resultadoVigente = resultado?.bus_id === unidad?.interno ? resultado : null;
  const yaResuelta =
    resultadoVigente &&
    ordenes.some((o) => o.command_id === resultadoVigente.command_id && o.estado !== 'PENDIENTE');
  const ordenActiva = pendienteServidor
    ? resultadoVigente?.command_id === pendienteServidor.command_id &&
      resultadoVigente.estado !== 'PENDIENTE'
      ? null
      : pendienteServidor
    : resultadoVigente?.estado === 'PENDIENTE' && !yaResuelta
      ? resultadoVigente
      : null;
  const destinos =
    datos?.posiciones.filter((p) => p.ramal === unidad?.ramal && p.id_anden !== unidad?.origen) ??
    [];
  async function enviar(e) {
    e?.preventDefault();
    if (bloqueo.current) return;
    const orden = pendiente || {
      commandId: crypto.randomUUID(),
      busId: unidad.id,
      accion,
      destino: accion === 'REASIGNAR' ? destino : null,
      motivo,
      expectedVersion: datos.revision,
    };
    try {
      sessionStorage.setItem(clave, JSON.stringify(orden));
    } catch {
      /* La identidad se conserva en memoria si el almacenamiento está bloqueado. */
    }
    setPendiente(orden);
    bloqueo.current = true;
    setEnviando(true);
    try {
      const r = await apiJSON('/api/despacho/ordenes', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(orden),
      });
      setResultado(r);
      setPendiente(null);
      sessionStorage.removeItem(clave);
      setMotivo('');
      setRevision((v) => v + 1);
    } catch (e) {
      setResultado({
        estado: 'RESULTADO INCIERTO',
        detalle: `${e.message}. Consulta o reenvía la misma orden; no se creará otra.`,
      });
    } finally {
      bloqueo.current = false;
      setEnviando(false);
    }
  }
  async function consultarPendiente() {
    if (bloqueo.current) return;
    bloqueo.current = true;
    setEnviando(true);
    try {
      const r = await apiJSON(`/api/despacho/ordenes/${encodeURIComponent(pendiente.commandId)}`);
      setResultado(r);
      setPendiente(null);
      sessionStorage.removeItem(clave);
      setRevision((v) => v + 1);
    } catch (e) {
      setResultado({
        estado: 'SIN CONFIRMACIÓN',
        detalle:
          e.status === 404
            ? 'No se ha registrado. Puedes reenviar exactamente la misma orden.'
            : e.message,
      });
    } finally {
      bloqueo.current = false;
      setEnviando(false);
    }
  }
  async function cancelar(id) {
    if (bloqueo.current) return;
    bloqueo.current = true;
    setEnviando(true);
    try {
      setResultado(
        await apiJSON(`/api/despacho/ordenes/${encodeURIComponent(id)}/cancelar`, {
          method: 'POST',
        }),
      );
      setRevision((v) => v + 1);
    } catch (e) {
      setResultado({
        estado: 'SIN CONFIRMACIÓN',
        detalle: `${e.message}. Actualiza para comprobar el resultado.`,
      });
    } finally {
      bloqueo.current = false;
      setEnviando(false);
    }
  }
  return (
    <section
      className="bg-card border border-border rounded-xl p-4 md:p-6 space-y-4"
      aria-labelledby="despacho-titulo"
    >
      <div>
        <h2 id="despacho-titulo" className="text-lg font-semibold">
          Despacho real
        </h2>
        <p className="text-sm text-muted mt-1">
          Coordina el movimiento con el conductor. La posición cambia al recibir la confirmación
          RFID.
        </p>
      </div>
      {error && (
        <p role="alert" className="text-negative">
          No se pudo actualizar: {error}. Las acciones están deshabilitadas.
        </p>
      )}
      {!administrador && (
        <p className="text-sm text-muted">
          Consulta disponible. Solo administradores pueden emitir órdenes.
        </p>
      )}
      {pendiente && (
        <div
          role="status"
          className="border border-warning-border bg-warning-soft rounded-lg p-4 space-y-3"
        >
          <p>Orden {pendiente.commandId} sin resultado confirmado.</p>
          <div className="flex flex-wrap gap-2">
            <button className="telemetry-button" disabled={enviando} onClick={consultarPendiente}>
              Consultar resultado
            </button>
            <button
              className="telemetry-button"
              disabled={enviando || !administrador}
              onClick={enviar}
            >
              Reenviar misma orden
            </button>
          </div>
        </div>
      )}
      <label className="telemetry-field">
        Unidad observada
        <select
          value={seleccion}
          disabled={enviando || Boolean(pendiente)}
          onChange={(e) => {
            setSeleccion(e.target.value);
            setAccion('REASIGNAR');
            setDestino('');
            setMotivo('');
            setResultado(null);
            requestAnimationFrame(() => detalle.current?.focus());
          }}
        >
          <option value="">Selecciona un autobús</option>
          {(datos?.unidades ?? []).map((u) => (
            <option key={u.id} value={u.id}>
              {u.id} · {u.placa} · {u.origen || 'En terminal'}
            </option>
          ))}
        </select>
      </label>
      {datos && !datos.unidades.length && (
        <p className="text-muted">
          Sin recorridos reales activos. Las unidades aparecerán al recibir observaciones RFID
          válidas.
        </p>
      )}
      {unidad && (
        <div ref={detalle} tabIndex={-1} className="space-y-4">
          <p className="font-medium">
            {unidad.placa} · {unidad.origen || 'En terminal'}{' '}
            <span className="text-muted">· {unidad.estado}</span>
          </p>
          <p className="text-sm text-muted">Última observación: {fechaHora(unidad.ultimo_ms)}</p>
          {ordenActiva ? (
            <div className="space-y-3">
              <p>Orden pendiente: {ordenActiva.accion}. Se espera confirmación por RFID.</p>
              {administrador && (
                <button
                  className="telemetry-button"
                  disabled={enviando || Boolean(error)}
                  onClick={() => cancelar(ordenActiva.command_id)}
                >
                  Cancelar orden pendiente
                </button>
              )}
            </div>
          ) : (
            administrador &&
            !pendiente && (
              <form onSubmit={enviar} className="grid gap-4 sm:grid-cols-2">
                <label className="telemetry-field">
                  Acción
                  <select
                    value={accion}
                    disabled={enviando}
                    onChange={(e) => {
                      setAccion(e.target.value);
                      setDestino('');
                    }}
                  >
                    <option value="REASIGNAR">Reasignar posición</option>
                    {['IDA', 'REGRESO'].includes(unidad.grupo) && (
                      <option value="LIBERAR_EXTERIOR">Liberar posición exterior</option>
                    )}
                  </select>
                </label>
                {accion === 'REASIGNAR' && (
                  <label className="telemetry-field">
                    Destino compatible
                    <select
                      required
                      value={destino}
                      disabled={enviando}
                      onChange={(e) => setDestino(e.target.value)}
                    >
                      <option value="">Selecciona un destino</option>
                      {destinos.map((p) => (
                        <option key={p.id_anden} value={p.id_anden}>
                          {p.id_anden} · capacidad {p.capacidad}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
                <label className="telemetry-field sm:col-span-2">
                  Motivo
                  <textarea
                    required
                    maxLength={500}
                    value={motivo}
                    disabled={enviando}
                    onChange={(e) => setMotivo(e.target.value)}
                    className="min-h-24 rounded-lg border border-border bg-background p-3 text-main"
                  />
                </label>
                <p className="text-sm text-muted sm:col-span-2">
                  Al confirmar se registra una orden pendiente. La disponibilidad y el estado se
                  validan nuevamente en el servidor.
                </p>
                <button
                  type="submit"
                  className="telemetry-button telemetry-primary sm:col-span-2"
                  disabled={
                    enviando ||
                    Boolean(error) ||
                    !motivo.trim() ||
                    (accion === 'REASIGNAR' && !destino)
                  }
                >
                  {enviando ? 'Registrando…' : 'Confirmar orden de movimiento'}
                </button>
              </form>
            )
          )}
        </div>
      )}
      {resultado && (
        <p role="status" className="rounded-lg bg-subtle p-4 break-words">
          <strong>{resultado.estado}</strong> · {resultado.detalle}
        </p>
      )}
      <details>
        <summary className="cursor-pointer py-3 font-medium">
          Órdenes pendientes y recientes · {ordenes.length}
        </summary>
        <ul className="divide-y divide-border">
          {ordenes.map((o) => (
            <li key={o.command_id} className="py-3 text-sm break-words">
              <strong>
                {o.accion} · {o.estado}
              </strong>
              <p>{o.detalle}</p>
              <p className="text-muted">
                {o.actor} · {fechaHora(o.creado_ms)} · {o.motivo}
              </p>
            </li>
          ))}
        </ul>
      </details>
    </section>
  );
}
