// src/api/historicoService.js
import { apiJSON } from './http';

export const historicoService = {
  /**
   * Obtiene la lista de jornadas registradas y KPIs consolidados.
   */
  getResumen: async (desde = null, hasta = null, entorno = 'REAL', canal = 'REAL') => {
    const params = new URLSearchParams();
    if (desde) params.append('desde', desde);
    if (hasta) params.append('hasta', hasta);
    params.append('entorno', entorno);
    params.append('canal', canal);
    const qs = params.toString() ? `?${params.toString()}` : '';
    return apiJSON(`/api/historico/resumen${qs}`);
  },

  /**
   * Obtiene el detalle exhaustivo de una jornada por ruta y franja horaria.
   */
  getDetalleDia: async (
    fecha,
    ruta = 'ALL',
    franja = 'COMPLETA',
    entorno = 'REAL',
    canal = 'REAL',
  ) => {
    const params = new URLSearchParams();
    if (ruta) params.append('ruta', ruta);
    if (franja) params.append('franja', franja);
    params.append('entorno', entorno);
    params.append('canal', canal);
    const qs = params.toString() ? `?${params.toString()}` : '';
    return apiJSON(`/api/historico/dia/${encodeURIComponent(fecha)}${qs}`);
  },

  getBloque: async (fecha, ruta = 'ALL', franja = 'COMPLETA', entorno = 'REAL', canal = 'REAL') => {
    const params = new URLSearchParams({ ruta, franja, entorno, canal });
    return apiJSON(`/api/historico/bloque/${encodeURIComponent(fecha)}?${params}`);
  },

  analizarBloque: async (
    fecha,
    ruta = 'ALL',
    franja = 'COMPLETA',
    entorno = 'REAL',
    canal = 'REAL',
  ) =>
    apiJSON('/api/experimentos/analizar-bloque-historico', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ fecha, ruta, franja, entorno, canal }),
    }),

  listarExperimentos: async () => apiJSON('/api/experimentos/historico'),

  obtenerExperimento: async (id) =>
    apiJSON(`/api/experimentos/historico/${encodeURIComponent(id)}`),
};
