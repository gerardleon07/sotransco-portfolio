import { getAppConfig } from '../hooks/useAppConfig.js';
export function fechaHora(value, soloHora = false) {
  const config = getAppConfig();
  const date = value instanceof Date ? value : new Date(value);
  if (!Number.isFinite(date.getTime())) return 'Sin fecha';
  return soloHora
    ? date.toLocaleTimeString(config.idioma, { timeZone: config.zonaHoraria })
    : date.toLocaleString(config.idioma, { timeZone: config.zonaHoraria });
}
