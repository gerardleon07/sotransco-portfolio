import { useState } from 'react';
import { DEFAULT_TEST_CHANNEL, setDataSource, useDataSource } from '../hooks/useDataSource.js';
export function DataSourceControl() {
  const { entorno, canal } = useDataSource();
  const [draft, setDraft] = useState(entorno === 'PRUEBA' ? canal : DEFAULT_TEST_CHANNEL);
  return (
    <section
      className="rounded-xl border border-border bg-card p-4 flex flex-wrap items-center gap-3"
      aria-label="Fuente global de datos"
    >
      <div className="mr-auto">
        <strong>{entorno === 'PRUEBA' ? 'Modo de pruebas' : 'Operación real'}</strong>
        <p className="text-sm text-muted">
          Fuente global: {entorno} · {canal}. Dashboard, RFID, estadísticas e histórico.
        </p>
      </div>
      <label className="text-sm">
        Canal de pruebas{' '}
        <input
          className="rounded border border-border bg-background p-2"
          value={draft}
          maxLength={100}
          onChange={(e) => setDraft(e.target.value)}
        />
      </label>
      <button
        className="telemetry-button"
        disabled={!draft.trim()}
        onClick={() => setDataSource('PRUEBA', draft)}
      >
        Activar pruebas
      </button>
      {entorno === 'PRUEBA' && (
        <button className="telemetry-button" onClick={() => setDataSource('REAL')}>
          Volver a real
        </button>
      )}
      {entorno === 'PRUEBA' && (
        <p className="w-full text-sm text-warning" role="status">
          Datos de pruebas. Los bloques enviados al simulador conservan este canal. Catálogos y
          configuración siguen siendo compartidos.
        </p>
      )}
    </section>
  );
}
