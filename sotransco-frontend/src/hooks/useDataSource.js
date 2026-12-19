import { useSyncExternalStore } from 'react';
const key = 'sotransco.data-source';
export const DEFAULT_TEST_CHANNEL = 'observacion-20261106';
let source = { entorno: 'REAL', canal: 'REAL' };
try {
  const saved = JSON.parse(localStorage.getItem(key));
  if (saved?.entorno === 'PRUEBA' && typeof saved.canal === 'string' && saved.canal.trim())
    source = { entorno: 'PRUEBA', canal: saved.canal.trim() };
} catch {
  /* Storage may be unavailable. */
}
const listeners = new Set();
export function setDataSource(entorno, canal = DEFAULT_TEST_CHANNEL) {
  if (!['REAL', 'PRUEBA'].includes(entorno) || !canal.trim() || canal.trim().length > 100) return;
  source = { entorno, canal: entorno === 'REAL' ? 'REAL' : canal.trim() };
  try {
    localStorage.setItem(key, JSON.stringify(source));
  } catch {
    /* Keep the selection in memory. */
  }
  listeners.forEach((fn) => fn());
}
function subscribe(fn) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}
export function useDataSource() {
  return useSyncExternalStore(subscribe, () => source);
}
