import { apiJSON } from '../../api/http.js';
const consulta = (ruta, parametros) => apiJSON(`${ruta}?${new URLSearchParams(parametros)}`);
export const obtenerContrato = () => apiJSON('/api/contrato');
export const obtenerSettings = () => apiJSON('/api/settings');
export const obtenerAuditoria = () => apiJSON('/api/settings/auditoria');
export const obtenerMiSesion = () => apiJSON('/api/auth/me');
export const metricasSimuladas = (sesionId, desde, hasta) =>
  consulta('/api/metricas/simulacion', { sesionId, desde, hasta });
export const metricasReales = (desde, hasta) => consulta('/api/metricas/real', { desde, hasta });
export const metricasPruebaRemota = (canal, desde, hasta) =>
  consulta('/api/metricas/pruebas', { canal, desde, hasta });
export const obtenerPruebasRemotas = (canal) => consulta('/api/observaciones/pruebas', { canal });
export const obtenerPanelPruebaRemota = (canal) =>
  consulta('/api/observaciones/pruebas/panel', { canal });
export function guardarCatalogo(tipo, idInterno, datos) {
  if (!['autobuses', 'lectores', 'andenes', 'conductores'].includes(tipo))
    throw new Error('Tipo de catálogo inválido');
  const ruta = `/api/settings/${tipo}${idInterno ? `/${encodeURIComponent(idInterno)}` : ''}`;
  return apiJSON(ruta, {
    method: idInterno ? 'PUT' : 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  });
}
export const asignarConductor = (conductorId, autobusId) =>
  apiJSON('/api/settings/conductores/asignaciones', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ conductorId, autobusId }),
  });
export const guardarParametros = (datos) =>
  apiJSON('/api/settings/parametros', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos),
  });
