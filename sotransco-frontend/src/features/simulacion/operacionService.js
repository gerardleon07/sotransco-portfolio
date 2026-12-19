import { apiFetch } from '../../api/http.js';

// Usa la autenticación existente. Nunca reintenta escrituras automáticamente.
export async function solicitarOperacion(ruta, { signal, cuerpo } = {}) {
  const controller = new AbortController();
  const cancelar = () => controller.abort();
  if (signal?.aborted) cancelar();
  signal?.addEventListener('abort', cancelar, { once: true });
  let agotado = false;
  const timeout = setTimeout(() => {
    agotado = true;
    controller.abort();
  }, 15000);
  try {
    const response = await apiFetch(ruta, {
      method: cuerpo === undefined ? 'GET' : 'POST',
      cache: 'no-store',
      headers: cuerpo === undefined ? undefined : { 'Content-Type': 'application/json' },
      body: cuerpo === undefined ? undefined : JSON.stringify(cuerpo),
      signal: controller.signal,
    });
    const texto = await response.text();
    let datos;
    try {
      datos = texto ? JSON.parse(texto) : null;
    } catch {
      const fallo = new Error(
        `El servidor devolvió una respuesta ilegible (HTTP ${response.status}).`,
      );
      fallo.status = response.status;
      throw fallo;
    }
    if (!response.ok) {
      const fallo = new Error(
        datos?.mensaje || `No se pudo completar la solicitud (HTTP ${response.status}).`,
      );
      fallo.status = response.status;
      fallo.codigo = datos?.codigo;
      throw fallo;
    }
    return datos;
  } catch (error) {
    if (agotado) {
      const fallo = new Error('El servidor no respondió en 15 segundos.');
      fallo.name = 'TimeoutError';
      throw fallo;
    }
    throw error;
  } finally {
    clearTimeout(timeout);
    signal?.removeEventListener('abort', cancelar);
  }
}

const mapa = (valor) => valor !== null && typeof valor === 'object' && !Array.isArray(valor);
export function validarEstado(estado) {
  if (
    !estado?.sesionId ||
    !['DETENIDO', 'EJECUTANDO', 'PAUSADO'].includes(estado.estadoMotor) ||
    !Number.isFinite(estado.tiempoActual) ||
    !mapa(estado.detallesUnidades) ||
    !mapa(estado.accionesDisponibles) ||
    !mapa(estado.colas) ||
    !Array.isArray(estado.bitacoraMotor)
  ) {
    throw new Error('La respuesta del simulador no contiene el contrato de operación esperado.');
  }
  return estado;
}
export function validarCatalogos(datos) {
  if (!Array.isArray(datos?.autobuses) || !Array.isArray(datos?.andenes)) {
    throw new Error('No se pudo interpretar el catálogo de autobuses y andenes.');
  }
  return datos;
}
