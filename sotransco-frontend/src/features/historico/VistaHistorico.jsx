import { programarConsulta } from '../../utils/consultaInicial.js';
import { laboratorioService } from '../laboratorio/laboratorioService.js';
import { useDataSource } from '../../hooks/useDataSource.js';
import { fechaHora } from '../../utils/formatoRegional.js';
import { useState, useEffect, useRef, useCallback } from 'react';
import { HistorialMonitoreo } from '../monitoreo/HistorialMonitoreo.jsx';
import { DetalleTelemetria } from '../monitoreo/DetalleTelemetria.jsx';
import { historicoService } from './historicoService.js';

/**
 * VistaHistorico - Componente contenedor del módulo Histórico.
 *
 * Encapsula:
 * - Ciclo de vida y llamadas a `historicoService`
 * - Gestión de estados de carga y errores de conexión con el backend
 * - Transición entre la lista diaria (HistorialMonitoreo) y el detalle (DetalleTelemetria)
 * - Navegación externa hacia el Simulador u otros módulos
 */
export function VistaHistorico({ onNavegar, onAnalizarEnSimulador }) {
  const vivo = useRef(false),
    preparando = useRef(false);
  const [preparandoLaboratorio, setPreparandoLaboratorio] = useState(false);
  useEffect(() => {
    vivo.current = true;
    return () => {
      vivo.current = false;
    };
  }, []);
  const [diaDetalle, setDiaDetalle] = useState(null);
  const [historicoResumen, setHistoricoResumen] = useState(null);
  const [cargandoHistorico, setCargandoHistorico] = useState(false);
  const [errorHistorico, setErrorHistorico] = useState(null);
  const [experimentos, setExperimentos] = useState([]);
  const [cargandoExperimentos, setCargandoExperimentos] = useState(false);
  const [errorExperimentos, setErrorExperimentos] = useState(null);
  const [experimentoAbierto, setExperimentoAbierto] = useState(null);

  const [detalleDiaData, setDetalleDiaData] = useState(null);
  const [errorDetalle, setErrorDetalle] = useState(null);
  const [desde, setDesde] = useState('');
  const [hasta, setHasta] = useState('');
  const [filtroRutaDetalle, setFiltroRutaDetalle] = useState('ALL');
  const [filtroFranjaDetalle, setFiltroFranjaDetalle] = useState('COMPLETA');
  const { entorno, canal } = useDataSource();

  const consultarResumenHistorico = useCallback(() => {
    setCargandoHistorico(true);
    setErrorHistorico(null);
    historicoService
      .getResumen(desde || null, hasta || null, entorno, canal)
      .then((r) => {
        setHistoricoResumen(r);
        setErrorHistorico(null);
      })
      .catch((e) => {
        setHistoricoResumen(null);
        setErrorHistorico(e.message || 'Sin conexión con el backend (http://localhost:8080).');
      })
      .finally(() => setCargandoHistorico(false));
  }, [desde, hasta, entorno, canal]);

  const consultarDetalleDia = useCallback(
    (fecha, ruta, franja) => {
      setErrorDetalle(null);
      historicoService
        .getDetalleDia(fecha, ruta, franja, entorno, canal)
        .then((r) => {
          setDetalleDiaData(r);
          setErrorDetalle(null);
        })
        .catch((e) => {
          setDetalleDiaData(null);
          setErrorDetalle(
            e.message || 'Sin conexión con el backend para consultar el detalle de la jornada.',
          );
        });
    },
    [entorno, canal],
  );

  const consultarExperimentos = useCallback(() => {
    setCargandoExperimentos(true);
    setErrorExperimentos(null);
    historicoService
      .listarExperimentos()
      .then((r) => setExperimentos(Array.isArray(r) ? r : []))
      .catch((e) =>
        setErrorExperimentos(e.message || 'No se pudieron consultar los análisis guardados.'),
      )
      .finally(() => setCargandoExperimentos(false));
  }, []);

  const abrirExperimento = async (id) => {
    setErrorExperimentos(null);
    try {
      setExperimentoAbierto(await historicoService.obtenerExperimento(id));
    } catch (e) {
      setErrorExperimentos(e.message || 'No se pudo recuperar el análisis guardado.');
    }
  };

  useEffect(
    () =>
      programarConsulta(() => {
        consultarResumenHistorico();
        consultarExperimentos();
      }),
    [consultarResumenHistorico, consultarExperimentos],
  );

  useEffect(() => {
    if (diaDetalle) {
      const fecha = diaDetalle.fechaIso || diaDetalle.fecha;
      return programarConsulta(() =>
        consultarDetalleDia(fecha, filtroRutaDetalle, filtroFranjaDetalle),
      );
    }
  }, [diaDetalle, filtroRutaDetalle, filtroFranjaDetalle, consultarDetalleDia]);

  return (
    <div className="space-y-4">
      {/* ── Vista de Lista de Jornadas ── */}
      {!diaDetalle && (
        <>
          <section
            className="rounded-xl border border-border bg-card p-4"
            aria-labelledby="experimentos-title"
          >
            <div className="mb-4 flex flex-wrap items-end gap-3">
              <label className="text-sm text-muted flex flex-col gap-1">
                Entorno
                <select
                  value={entorno}
                  disabled
                  className="min-h-10 rounded border border-border bg-card px-2 text-main"
                >
                  <option value="REAL">Real</option>
                  <option value="PRUEBA">Pruebas</option>
                </select>
              </label>
              <label className="text-sm text-muted flex flex-col gap-1">
                Canal
                <input
                  value={canal}
                  readOnly
                  className="min-h-10 rounded border border-border bg-card px-2 text-main"
                />
              </label>
              <span className="rounded-full border border-border px-3 py-1 text-sm text-muted">
                {entorno} · {canal}
              </span>
            </div>
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 id="experimentos-title" className="font-semibold text-main">
                  Análisis guardados
                </h2>
                <p className="text-sm text-muted">
                  Resultados persistidos para consultarlos después de cerrar o reiniciar la
                  aplicación.
                </p>
              </div>
              <button
                className="telemetry-button"
                onClick={consultarExperimentos}
                disabled={cargandoExperimentos}
              >
                {cargandoExperimentos ? 'Consultando…' : 'Actualizar'}
              </button>
            </div>
            {errorExperimentos && (
              <p role="alert" className="mt-3 text-sm text-negative">
                {errorExperimentos}
              </p>
            )}
            {experimentoAbierto && (
              <details open className="mt-4 rounded-lg border border-border bg-background p-3">
                <summary className="cursor-pointer text-sm font-medium">
                  Detalle del análisis {experimentoAbierto.id}
                </summary>
                <pre className="mt-3 max-h-80 overflow-auto whitespace-pre-wrap text-xs text-muted">
                  {JSON.stringify(experimentoAbierto.resultado, null, 2)}
                </pre>
              </details>
            )}
            {!experimentos.length && !cargandoExperimentos && !errorExperimentos ? (
              <p className="mt-3 text-sm text-muted">Todavía no hay análisis guardados.</p>
            ) : (
              <div className="mt-3 grid gap-2 md:grid-cols-2">
                {experimentos.map((e) => (
                  <button
                    key={e.id}
                    type="button"
                    onClick={() => abrirExperimento(e.id)}
                    className="rounded-lg border border-border bg-background p-3 text-left hover:border-control"
                  >
                    <strong className="block text-sm text-main">
                      {e.fecha} · {e.ruta}
                    </strong>
                    <span className="block text-xs text-muted">
                      {e.franja} · {fechaHora(Number(e.creado_ms))}
                    </span>
                  </button>
                ))}
              </div>
            )}
          </section>
          {errorHistorico && (
            <div className="p-4 bg-negative-soft border border-negative-border text-negative rounded-xl text-sm font-medium flex flex-wrap items-center justify-between gap-3">
              <div>
                <strong>Sin conexión con el backend:</strong> {errorHistorico}
                <p className="text-xs text-muted mt-0.5">
                  Inicia el servidor Spring Boot en el puerto 8080 para consultar las jornadas
                  reales de la terminal.
                </p>
              </div>
              <button onClick={consultarResumenHistorico} className="telemetry-button">
                Reintentar
              </button>
            </div>
          )}

          <HistorialMonitoreo
            registros={historicoResumen?.registros ?? []}
            resumen={historicoResumen?.resumen ?? {}}
            paginaActual={1}
            totalPaginas={1}
            cargando={cargandoHistorico}
            onConsultar={consultarResumenHistorico}
            desde={desde}
            hasta={hasta}
            onDesdeChange={setDesde}
            onHastaChange={setHasta}
            onVerDia={(reg) => {
              setDiaDetalle(reg);
              setDetalleDiaData(null);
            }}
            onVerRfid={() => onNavegar?.('rfid')}
          />
        </>
      )}

      {/* ── Vista de Detalle de una Jornada ── */}
      {diaDetalle && (
        <>
          {errorDetalle && (
            <div className="p-4 bg-negative-soft border border-negative-border text-negative rounded-xl text-sm font-medium flex flex-wrap items-center justify-between gap-3">
              <div>
                <strong>Error de consulta:</strong> {errorDetalle}
              </div>
              <button
                onClick={() => {
                  const fecha = diaDetalle.fechaIso || diaDetalle.fecha;
                  consultarDetalleDia(fecha, filtroRutaDetalle, filtroFranjaDetalle);
                }}
                className="telemetry-button"
              >
                Reintentar día
              </button>
            </div>
          )}

          <DetalleTelemetria
            titulo={
              detalleDiaData?.titulo ??
              (diaDetalle ? 'Operación del ' + diaDetalle.fecha : 'Operación del día')
            }
            subtitulo={detalleDiaData?.subtitulo ?? 'Resumen del día · Hora de El Salvador'}
            rutasFiltro={detalleDiaData?.rutasFiltro ?? []}
            franjasHorarias={detalleDiaData?.franjasHorarias ?? []}
            franjaSeleccionada={filtroFranjaDetalle}
            onFranjaChange={setFiltroFranjaDetalle}
            rutaSeleccionada={filtroRutaDetalle}
            onRutaChange={setFiltroRutaDetalle}
            kpis={detalleDiaData?.kpis ?? {}}
            graficasEspera={detalleDiaData?.graficasEspera ?? []}
            graficasViajes={detalleDiaData?.graficasViajes ?? []}
            detalleRutas={detalleDiaData?.detalleRutas ?? []}
            atencionRutas={detalleDiaData?.atencionRutas ?? []}
            hallazgos={detalleDiaData?.hallazgos ?? []}
            pendientesAlCierre={detalleDiaData?.pendientesAlCierre ?? 0}
            onVolver={() => {
              setDiaDetalle(null);
              setDetalleDiaData(null);
              setErrorDetalle(null);
            }}
            preparandoLaboratorio={preparandoLaboratorio}
            onAnalizarEnSimulador={async () => {
              if (preparando.current) return;
              preparando.current = true;
              setPreparandoLaboratorio(true);
              try {
                const fecha = diaDetalle.fechaIso || diaDetalle.fecha;
                const caso = await laboratorioService.preparar(fecha, entorno, canal);
                if (vivo.current) onAnalizarEnSimulador?.(caso);
              } catch (e) {
                if (vivo.current)
                  setErrorDetalle(e.message || 'No se pudo preparar el día para el laboratorio.');
              } finally {
                preparando.current = false;
                if (vivo.current) setPreparandoLaboratorio(false);
              }
            }}
          />
        </>
      )}
    </div>
  );
}
