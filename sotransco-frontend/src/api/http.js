const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080').replace(/\/+$/, '');
const CLAVE = 'sotransco.accessToken';

export function guardarSesion(datos) {
  if (!datos?.accessToken)
    throw new Error(
      'El backend no devolvió una sesión válida. Revisa que esté desplegada la nueva versión.',
    );
  sessionStorage.removeItem('sotransco.metricas.referencia');
  sessionStorage.setItem(CLAVE, datos.accessToken);
  const usuario = { ...datos };
  delete usuario.accessToken;
  delete usuario.tokenType;
  return usuario;
}
export function borrarSesion() {
  sessionStorage.removeItem(CLAVE);
  sessionStorage.removeItem('sotransco.metricas.referencia');
}
export async function apiFetch(ruta, opciones = {}) {
  const direccion = typeof ruta === 'string' && ruta.startsWith('/') ? `${API}${ruta}` : ruta;
  const destino = new URL(direccion, window.location.href);
  const base = new URL(API);
  const propia = destino.origin === base.origin && destino.pathname.startsWith('/api/');
  const headers = new Headers(opciones.headers);
  if (propia) {
    const token = sessionStorage.getItem(CLAVE);
    if (token && !headers.has('Authorization')) headers.set('Authorization', `Bearer ${token}`);
  }
  const respuesta = await fetch(direccion, { ...opciones, headers });
  if (propia && respuesta.status === 401 && destino.pathname !== '/api/auth/login') {
    borrarSesion();
    window.dispatchEvent(new Event('sotransco-sesion-caducada'));
  }
  return respuesta;
}
export async function apiJSON(ruta, opciones = {}) {
  const controller = new AbortController();
  const limite = setTimeout(() => controller.abort(), 15000);
  try {
    const respuesta = await apiFetch(ruta, { ...opciones, signal: controller.signal });
    const texto = await respuesta.text();
    let datos;
    try {
      datos = texto ? JSON.parse(texto) : null;
    } catch {
      throw new Error(`Respuesta inválida (HTTP ${respuesta.status})`);
    }
    if (!respuesta.ok) {
      const error = new Error(datos?.mensaje || `HTTP ${respuesta.status}`);
      error.status = respuesta.status;
      error.codigo = datos?.codigo;
      throw error;
    }
    return datos;
  } finally {
    clearTimeout(limite);
  }
}
export async function cerrarSesion() {
  try {
    await apiJSON('/api/auth/logout', { method: 'POST' });
  } finally {
    borrarSesion();
  }
}
