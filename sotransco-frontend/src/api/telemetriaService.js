const API_BASE_URL = 'http://localhost:8080/api/telemetria';

export const telemetriaService = {
  // Obtener el estado actual consolidado para el Dashboard
  getDashboardState: async () => {
    const response = await fetch(`${API_BASE_URL}/estado`);
    if (!response.ok) throw new Error('Error al obtener datos de telemetría');
    return response.json();
  },

  registrarEvento: async (telemetriaDTO) => {
    const response = await fetch(`${API_BASE_URL}/registro`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(telemetriaDTO),
    });
    if (!response.ok) throw new Error('Error al registrar evento');
    return response.json();
  },
};
