import { useAppConfig } from './hooks/useAppConfig.js';
import { cerrarSesion, borrarSesion } from './api/http.js';
import { useState, useEffect } from 'react';
import { useDataSource } from './hooks/useDataSource.js';
import { DataSourceControl } from './ui/DataSourceControl.jsx';
import { useTheme } from './hooks/useTheme.js';
import { useTelemetry } from './features/monitoreo/useTelemetry.js';
import { NavbarSuperior } from './ui/NavbarSuperior.jsx';
import { KpiCard } from './ui/KpiCard.jsx';
import { BayMonitor } from './features/monitoreo/BayMonitor.jsx';
import { BahiaMetrics, RouteCards } from './features/monitoreo/RouteMonitor.jsx';
import { DespachoReal } from './features/despacho/DespachoReal.jsx';
import { HistorialRfid } from './features/historico/HistorialRfid.jsx';
import { StatsModels } from './features/laboratorio/StatsModels.jsx';
import { BayControl } from './features/monitoreo/BayControl.jsx';
import { LaboratorioJornadas } from './features/laboratorio/LaboratorioJornadas.jsx';
import { VistaSimulador } from './features/simulacion/VistaSimulador.jsx';
import Login from './features/acceso/Login.jsx';
import { VistaSettings } from './features/administracion/VistaSettings.jsx';
import { VistaHistorico } from './features/historico/VistaHistorico.jsx';

export default function App() {
  useAppConfig();
  const { entorno, canal } = useDataSource();
  const sourceKey = `${entorno}:${canal}`;
  const panelRuta =
    entorno === 'PRUEBA'
      ? `/api/observaciones/pruebas/panel?canal=${encodeURIComponent(canal)}`
      : '/api/telemetria/estado';
  const { theme, toggleTheme } = useTheme();

  const [usuario, setUsuario] = useState(null);

  const [currentScreen, setCurrentScreen] = useState('dashboard');
  const [dashboardSection, setDashboardSection] = useState(null);
  const [casoSimulador, setCasoSimulador] = useState(null);
  const [simuladorLegado, setSimuladorLegado] = useState(false);
  const { data, loading, error } = useTelemetry(
    usuario && ['dashboard', 'bahias', 'estadisticas'].includes(currentScreen) ? 3000 : 0,
    panelRuta,
  );

  const [editorSettings, setEditorSettings] = useState({ dirty: false, busy: false });

  const puedeSalirSettings = () => {
    if (currentScreen !== 'settings') return true;
    if (editorSettings.busy) {
      window.alert('Espera a que termine la solicitud de Settings.');
      return false;
    }
    return (
      !editorSettings.dirty || window.confirm('Hay cambios sin guardar en Settings. ¿Descartarlos?')
    );
  };

  const navegar = (pantalla, seccion = null) => {
    if (pantalla === currentScreen && !seccion) return;
    if (!puedeSalirSettings()) return;
    if (pantalla === 'simulador') {
      setCasoSimulador(null);
      setSimuladorLegado(false);
    }
    setDashboardSection(pantalla === 'dashboard' ? seccion : null);
    setCurrentScreen(pantalla);
  };

  useEffect(() => {
    if (currentScreen !== 'dashboard' || !dashboardSection) return;
    const frame = requestAnimationFrame(() => {
      document
        .getElementById(dashboardSection)
        ?.scrollIntoView({ behavior: 'smooth', block: 'start' });
    });
    return () => cancelAnimationFrame(frame);
  }, [currentScreen, dashboardSection]);

  useEffect(() => {
    const caducada = () => {
      borrarSesion();
      setUsuario(null);
      setCurrentScreen('dashboard');
    };
    window.addEventListener('sotransco-sesion-caducada', caducada);
    return () => window.removeEventListener('sotransco-sesion-caducada', caducada);
  }, []);
  useEffect(() => {
    const caducada = () => {
      borrarSesion();
      setUsuario(null);
      setCurrentScreen('dashboard');
    };
    window.addEventListener('sotransco-sesion-caducada', caducada);
    return () => window.removeEventListener('sotransco-sesion-caducada', caducada);
  }, []);
  const salir = () => {
    if (!puedeSalirSettings()) return;
    cerrarSesion().catch(() => {});
    setUsuario(null);
    setCurrentScreen('dashboard');
  };

  // Reloj de hora de pared real
  const [horaReal, setHoraReal] = useState(new Date());
  useEffect(() => {
    const id = setInterval(() => setHoraReal(new Date()), 1000);
    return () => clearInterval(id);
  }, []);

  if (!usuario) {
    return (
      <Login
        theme={theme}
        onToggleTheme={toggleTheme}
        onLoginExitoso={(datos) => setUsuario(datos)}
      />
    );
  }

  const datosListos = data || { tiempoActual: 0, lambda: 0, mu: 0, bahias: [], bitacora: [] };

  // Pantallas que necesitan alto acotado para su scroll interno
  const altoPantalla = 'h-[calc(100vh-7rem)] min-h-[480px] flex flex-col min-h-0';

  return (
    <div className="min-h-screen bg-background text-main font-sans">
      <NavbarSuperior
        currentScreen={currentScreen}
        dashboardSection={dashboardSection}
        setCurrentScreen={navegar}
        usuario={usuario}
        onLogout={salir}
        horaReal={horaReal}
        theme={theme}
        onToggleTheme={toggleTheme}
      />

      <main className="mx-auto w-full max-w-[1200px] space-y-6 p-4 md:p-6">
        <DataSourceControl />
        <div key={sourceKey} className="space-y-6">
          {error && (
            <div className="p-4 bg-negative-soft border border-negative-border text-negative rounded-xl text-sm font-medium">
              {`Error de conexión con la Web API: ${error}`}
            </div>
          )}

          {currentScreen === 'dashboard' && (
            <>
              <section
                id="dashboard-resumen"
                aria-labelledby="resumen-title"
                className="scroll-mt-24 space-y-6 rounded-xl border border-border bg-subtle p-3 sm:p-4 md:p-6"
              >
                <header className="border-b border-border px-1 pb-4">
                  <div>
                    <h1 id="resumen-title" className="text-2xl font-semibold">
                      Resumen general
                    </h1>
                    <p className="text-sm text-muted mt-2">
                      Rutas, bahías, KPIs y alertas en vivo.
                    </p>
                    <p className="text-sm text-muted mt-1">
                      {loading
                        ? 'Consultando ocupación…'
                        : `${datosListos.bahias.filter((b) => !b.confirmado).length} posiciones sin confirmación reciente`}
                    </p>
                  </div>
                </header>
                {!loading && datosListos.bahias.some((b) => b.ocupacion > b.capacidad) && (
                  <p role="status" className="p-4 rounded-lg bg-warning-soft text-warning">
                    Hay posiciones con ocupación superior a su capacidad. Revisa el detalle antes de
                    emitir una orden.
                  </p>
                )}
                <RouteCards rutas={datosListos.rutas} />
                <BayMonitor bahias={datosListos.bahias} />
                <BahiaMetrics metricasBahias={datosListos.metricasBahias} />
                <section
                  className="grid grid-cols-2 gap-3 sm:grid-cols-3"
                  aria-label="Resumen de flujo"
                >
                  <KpiCard
                    title="Llegadas"
                    value={`${Number(datosListos.lambda).toFixed(2)} / min`}
                    loading={loading}
                  />
                  <KpiCard
                    title="Salidas"
                    value={`${Number(datosListos.mu).toFixed(2)} / min`}
                    loading={loading}
                  />
                  <KpiCard
                    title="Llegadas / salidas"
                    value={
                      datosListos.mu > 0
                        ? (datosListos.lambda / datosListos.mu).toFixed(2)
                        : 'Sin salidas'
                    }
                    loading={loading}
                  />
                </section>
              </section>
              <section
                id="dashboard-bahias"
                aria-labelledby="bahias-title"
                className="scroll-mt-24 space-y-6 rounded-xl border border-border bg-subtle p-3 sm:p-4 md:p-6"
              >
                <header className="border-b border-border px-1 pb-4">
                  <h2 id="bahias-title" className="text-2xl font-semibold">
                    Control de bahías
                  </h2>
                  <p className="text-sm text-muted mt-2">Ocupación y acciones operativas.</p>
                </header>
                <BayControl bahias={datosListos.bahias} loading={loading} />
                {entorno === 'REAL' && <DespachoReal usuario={usuario} />}
              </section>
              <section
                id="dashboard-rfid"
                aria-labelledby="rfid-title"
                className="scroll-mt-24 space-y-6 rounded-xl border border-border bg-subtle p-3 sm:p-4 md:p-6"
              >
                <header className="border-b border-border px-1 pb-4">
                  <h2 id="rfid-title" className="text-2xl font-semibold">
                    Monitoreo RFID
                  </h2>
                  <p className="text-sm text-muted mt-2">Lecturas de tags en tiempo real.</p>
                </header>
                <HistorialRfid />
              </section>
            </>
          )}

          {currentScreen === 'rfid' && <HistorialRfid />}

          {currentScreen === 'bahias' && (
            <>
              <BayControl bahias={datosListos.bahias} loading={loading} />
              {entorno === 'REAL' && <DespachoReal usuario={usuario} />}
            </>
          )}

          {currentScreen === 'estadisticas' && (
            <div className={altoPantalla}>
              <StatsModels data={datosListos} loading={loading} />
            </div>
          )}

          {currentScreen === 'settings' && (
            <VistaSettings usuario={usuario} onEditorState={setEditorSettings} />
          )}

          {currentScreen === 'historico' && (
            <VistaHistorico
              onNavegar={navegar}
              onAnalizarEnSimulador={(caso) => {
                if (!puedeSalirSettings()) return;
                setCasoSimulador({ ...caso, fuenteGlobal: sourceKey });
                setSimuladorLegado(false);
                setCurrentScreen('simulador');
              }}
            />
          )}

          {currentScreen === 'simulador' &&
            (simuladorLegado ? (
              <div className="space-y-4">
                <button className="telemetry-button" onClick={() => setSimuladorLegado(false)}>
                  Volver al laboratorio de jornadas
                </button>
                <VistaSimulador />
              </div>
            ) : (
              <LaboratorioJornadas
                casoInicial={casoSimulador?.fuenteGlobal === sourceKey ? casoSimulador : null}
                onHistorico={() => navegar('historico')}
                onLegado={() => setSimuladorLegado(true)}
              />
            ))}
        </div>
      </main>
    </div>
  );
}
