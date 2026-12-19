import { apiJSON } from '../../api/http.js';
const post = (ruta, datos) =>
  apiJSON(ruta, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  });
export const laboratorioService = {
  preparar: (fecha, entorno, canal) => post('/api/laboratorio/casos', { fecha, entorno, canal }),
  listar: (entorno, canal) =>
    apiJSON(`/api/laboratorio/ejecuciones?${new URLSearchParams({ entorno, canal })}`),
  obtener: (id) => apiJSON(`/api/laboratorio/ejecuciones/${encodeURIComponent(id)}`),
  analizar: (casoId, rutas, umbralIntervaloMinutos = 5) =>
    post('/api/laboratorio/ejecuciones', { casoId, rutas, umbralIntervaloMinutos }),
  proponer: (casoId, rutas, condiciones, analisisOrigenId) =>
    post('/api/laboratorio/ejecuciones', { casoId, rutas, condiciones, analisisOrigenId }),
};
