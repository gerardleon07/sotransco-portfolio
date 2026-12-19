import { apiFetch } from '../api/http';
import { useEffect, useState } from 'react';
const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080').replace(/\/+$/, '');
const vacio = () => ({
  lambda: 0,
  mu: 0,
  bahias: [],
  bitacora: [],
  tiempoActual: 0,
  estadoMotor: 'DETENIDO',
  sesionId: null,
});

export function useTelemetry(intervalo = 1000, ruta = '/api/telemetria/estado', revision = 0) {
  const [data, setData] = useState(vacio);
  const [loadedRoute, setLoadedRoute] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);
  const [ahora, setAhora] = useState(() => Date.now());
  useEffect(() => {
    if (!intervalo) return;
    const reloj = setInterval(() => setAhora(Date.now()), 1000);
    return () => clearInterval(reloj);
  }, [intervalo]);
  useEffect(() => {
    if (!intervalo) return;
    let vigente = true;
    let timer;
    let solicitud;
    let limite;
    async function consultar() {
      if (!vigente) return;
      const controller = new AbortController();
      solicitud = controller;
      let agotado = false;
      limite = setTimeout(() => {
        agotado = true;
        controller.abort();
      }, 15000);
      try {
        const response = await apiFetch(`${API}${ruta}`, {
          signal: controller.signal,
          cache: 'no-store',
        });
        if (!response.ok) throw new Error(`HTTP ${response.status}`);
        const r = await response.json();
        if (!vigente || controller.signal.aborted) return;
        setLoadedRoute(ruta);
        setData({
          lambda: Number(r.tasaLambda) || 0,
          mu: Number(r.tasaMu) || 0,
          tiempoActual: Number(r.tiempoActual) || 0,
          estadoMotor: r.estadoMotor || 'DETENIDO',
          sesionId: r.sesionId,
          bahias: (r.ocupacionAndenes || []).map((a) => ({
            ...a,
            autobus: a.autobuses?.length
              ? {
                  nombre: a.autobuses.map((b) => b.placa || b.id).join(', '),
                  ruta: a.autobuses.map((b) => b.ramal || 'Sin ramal').join(', '),
                }
              : null,
          })),
          bitacora: (r.ultimasLecturas || []).map((l) => ({
            idAnden:
              (r.ocupacionAndenes || []).find((a) => a.idLector === l.idLector)?.idAnden ??
              `Lector ${l.idLector}`,
            grupo: (r.ocupacionAndenes || []).find((a) => a.idLector === l.idLector)?.grupo,
            id: l.idRegistro,
            idAutobus: l.uidTag,
            idLector: l.idLector,
            timestamp: l.timestamp,
            eventoLogico: l.eventoLogico,
            timestampReloj: Number(l.tiempoSimulacion) || 0,
          })),
          rutas: Array.isArray(r.rutas) ? r.rutas : [],
          metricasBahias: Array.isArray(r.metricasBahias) ? r.metricasBahias : [],
        });
        setError(null);
      } catch (e) {
        if (vigente)
          setError(
            agotado
              ? 'El panel no respondió en 15 segundos. Se reintentará la consulta.'
              : e.message,
          );
      } finally {
        clearTimeout(limite);
        if (solicitud === controller) solicitud = null;
        if (vigente) {
          setLoading(false);
          timer = setTimeout(consultar, document.hidden ? Math.max(intervalo, 10000) : intervalo);
        }
      }
    }
    consultar();
    return () => {
      vigente = false;
      clearTimeout(timer);
      clearTimeout(limite);
      solicitud?.abort();
    };
  }, [intervalo, ruta, revision]);
  const visible = loadedRoute === ruta ? data : vacio();
  const bahias = visible.bahias.map((a) => {
    const desconocido = !a.observado || !a.ultimaLectura;
    const desactualizado =
      Boolean(error) || (!desconocido && ahora - a.ultimaLectura > a.vigenciaMs);
    return {
      ...a,
      confirmado: !desconocido && !desactualizado,
      estadoDato: desconocido
        ? 'Sin información'
        : desactualizado
          ? 'Desactualizado'
          : a.ocupacion > 0
            ? 'Ocupado'
            : 'Libre confirmado',
    };
  });
  return {
    data: { ...visible, bahias },
    error,
    loading: Boolean(intervalo) && (loading || loadedRoute !== ruta),
  };
}
