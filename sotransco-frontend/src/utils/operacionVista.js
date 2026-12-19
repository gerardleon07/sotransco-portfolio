import { getAppConfig } from '../hooks/useAppConfig.js';
export const ESTADOS = {
  DESEMBARCANDO: 'Desembarcando',
  ABORDANDO: 'Abordando',
  ABORDANDO_Y_DESEMBARCANDO: 'Abordando y desembarcando',
  DESCANSANDO: 'Descansando',
  EN_ESPERA_ANDEN: 'En espera de andén',
  LISTO_PARA_ABORDAJE: 'Listo para abordaje',
  LISTO_PARA_DESPACHO: 'Listo para despacho',
  DESPACHADO: 'Despachado',
  EN_CAMINO: 'En camino',
};
export const ACCIONES = {
  FIN_DESEMBARQUE: 'Finalizar desembarque',
  FIN_ABORDAJE: 'Finalizar abordaje',
  FIN_INTERCAMBIO_PASAJEROS: 'Finalizar intercambio',
  DESPACHO: 'Despachar',
};
export const EVENTOS = {
  LLEGADA_BUS: 'Llegada registrada',
  FIN_DESEMBARQUE: 'Fin de desembarque',
  INICIO_DESCANSO: 'Inicio de descanso',
  FIN_DESCANSO: 'Fin de descanso',
  LIBERACION_ANDEN: 'Liberación de andén',
  EN_ESPERA_ANDEN: 'En espera de andén',
  ASIGNACION_ANDEN: 'Asignación de andén',
  INICIO_ABORDAJE: 'Inicio de abordaje',
  INICIO_ABORDAJE_DIRECTO: 'Inicio de abordaje en el mismo andén',
  INICIO_INTERCAMBIO_PASAJEROS: 'Inicio de intercambio de pasajeros',
  FIN_INTERCAMBIO_PASAJEROS: 'Fin de intercambio de pasajeros',
  FIN_ABORDAJE: 'Fin de abordaje',
  DESPACHO: 'Despacho',
};
export const GRUPOS = {
  D: '53-D',
  TANDEM: '53-E / 53-G',
  A: '53-A',
  J: '53-J',
  IDA: 'Exterior · IDA',
  REGRESO: 'Exterior · REGRESO',
};
export function rutaLegible(ramal) {
  return String(ramal || 'Sin ruta')
    .replace(/^RUTA_/, '')
    .replace(/^53-?([A-Z])$/, '53-$1');
}
export function minuto(valor) {
  return Number.isFinite(valor)
    ? valor.toLocaleString(getAppConfig().idioma, { maximumFractionDigits: 1 })
    : '—';
}
export const enBahia = (ubicacion) => String(ubicacion || '').startsWith('BAHIA_');
export const activa = (unidad) => unidad.estado !== 'DESPACHADO';
export function ubicacionLegible(ubicacion, andenes = []) {
  if (!ubicacion) return 'Sin ubicación informada';
  if (ubicacion === 'FUERA') return 'Fuera de la terminal';
  if (enBahia(ubicacion)) return `Bahía ${rutaLegible(ubicacion.slice(6))}`;
  if (ubicacion.startsWith('FILA_'))
    return `Cola ${GRUPOS[ubicacion.slice(5)] || ubicacion.slice(5)}`;
  const anden = andenes.find((a) => a.idAnden === ubicacion);
  return anden?.nombre && anden.nombre !== ubicacion ? `${anden.nombre} · ${ubicacion}` : ubicacion;
}
export function tono(estado) {
  if (estado === 'LISTO_PARA_DESPACHO') return 'verde';
  if (estado === 'DESCANSANDO') return 'violeta';
  if (estado === 'EN_ESPERA_ANDEN') return 'ambar';
  if (estado === 'DESPACHADO') return 'neutro';
  return 'azul';
}
export function unidadesDe(estado, catalogos) {
  const buses = new Map(catalogos.autobuses.map((b) => [String(b.id), b]));
  return Object.entries(estado.detallesUnidades)
    .map(([id, detalle]) => ({
      ...buses.get(id),
      ...detalle,
      id,
      acciones: (estado.accionesDisponibles[id] || []).filter((a) => Object.hasOwn(ACCIONES, a)),
    }))
    .sort((a, b) => a.id.localeCompare(b.id, 'es', { numeric: true }));
}
// Solo ayuda de selección por grupo; los permisos exactos los valida Java.
export function grupoAdmite(grupo, ramal) {
  const grupos = {
    '53-D': ['D'],
    '53-E': ['TANDEM'],
    '53-G': ['TANDEM'],
    '53-A': ['A'],
    '53-J': ['J'],
    '53-C': ['IDA', 'REGRESO'],
    '53-K': ['IDA', 'REGRESO'],
  };
  return !grupo || (grupos[rutaLegible(ramal)] || []).includes(grupo);
}
// El contrato actual entrega bitacoraMotor como texto, no como hitos JSON.
// Si cambia el formato o un identificador contiene corchetes, se muestra el original.
// Nunca se reconstruye una ubicación histórica a partir del lector ni del estado actual.
export function interpretarHito(texto, indice) {
  const original = String(texto);
  const m = original.match(/^\[([^\]]+)\]\[t=([^\]]+)\]\[([^\]]+)\]\[([^\]]+)\]\[([^\]]+)\]$/);
  if (!m || !Number.isFinite(Number(m[2]))) return { indice, original };
  return {
    indice,
    original,
    evento: m[1],
    minuto: Number(m[2]),
    idBus: m[3],
    ubicacion: m[4],
    estado: m[5],
  };
}
