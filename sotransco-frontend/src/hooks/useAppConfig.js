import { useSyncExternalStore } from 'react';
import { apiJSON } from '../api/http.js';

const defaults = {
  nombre: 'SOTRANSCO',
  logotipo: '',
  zonaHoraria: 'America/El_Salvador',
  idioma: 'es-SV',
  mantenimiento: false,
};
let config = defaults;
let timer;
let pending = false;
const listeners = new Set();
async function refresh() {
  if (pending) return;
  pending = true;
  try {
    const data = await apiJSON('/api/configuracion-publica');
    if (!data || typeof data.nombre !== 'string') return;
    // Reject malformed regional settings before using Intl in render.
    new Intl.DateTimeFormat(data.idioma, { timeZone: data.zonaHoraria }).format();
    config = { ...defaults, ...data, mantenimiento: Boolean(data.mantenimiento) };
    document.title = `${config.nombre} · Control de terminal`;
    listeners.forEach((listener) => listener());
  } catch {
    /* The application remains available during a temporary read failure. */
  } finally {
    pending = false;
  }
}
function subscribe(listener) {
  listeners.add(listener);
  if (listeners.size === 1) {
    refresh();
    timer = setInterval(refresh, 30000);
    window.addEventListener('sotransco-config-updated', refresh);
  }
  return () => {
    listeners.delete(listener);
    if (!listeners.size) {
      clearInterval(timer);
      window.removeEventListener('sotransco-config-updated', refresh);
    }
  };
}
export function useAppConfig() {
  return useSyncExternalStore(
    subscribe,
    () => config,
    () => defaults,
  );
}

export function getAppConfig() {
  return config;
}
