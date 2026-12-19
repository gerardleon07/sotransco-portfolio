// src/components/NavbarSuperior.jsx
import { useState, useRef, useEffect } from 'react';
import {
  ChevronDown,
  LayoutDashboard,
  Radio,
  Bus,
  BarChart3,
  FlaskConical,
  Activity,
  Play,
  Pause,
  RotateCcw,
  LogOut,
  Settings,
  History,
} from 'lucide-react';

import { useAppConfig } from '../hooks/useAppConfig';
import { ThemeToggle } from './ThemeToggle';
import { Clock } from './Clock';
import { BusFront } from 'lucide-react';

// Estructura del menú central. `items` = dropdown simple, `panel` = dropdown especial
const NAV = [
  {
    id: 'dashboard',
    label: 'Inicio',
    icon: LayoutDashboard,
    items: [
      {
        screen: 'dashboard',
        section: 'dashboard-resumen',
        label: 'Resumen general',
        desc: 'Rutas, bahías, KPIs y alertas en vivo',
        icon: Activity,
      },
      {
        screen: 'dashboard',
        section: 'dashboard-bahias',
        label: 'Control de bahías',
        desc: 'Ocupación y acciones operativas',
        icon: Bus,
      },
      {
        screen: 'dashboard',
        section: 'dashboard-rfid',
        label: 'Monitoreo RFID',
        desc: 'Lecturas de tags en tiempo real',
        icon: Radio,
      },
    ],
  },
  {
    id: 'historico',
    label: 'Histórico',
    icon: History,
    items: [
      {
        screen: 'historico',
        label: 'Histórico operativo',
        desc: 'Días, rutas, franjas e incidencias',
        icon: History,
      },
      {
        screen: 'estadisticas',
        label: 'Modelos estadísticos',
        desc: 'Métricas y modelos del servicio',
        icon: BarChart3,
      },
    ],
  },
  { id: 'sim', label: 'Simulador', icon: FlaskConical, screen: 'simulador', panel: 'simulador' },
];

const SETTINGS_NAV = { id: 'settings', label: 'Configuración', icon: Settings, screen: 'settings' };

const pantallasDe = (n) => (n.items ? n.items.map((i) => i.screen) : [n.screen]);

function Panel({ open, align = 'left', ancho = 'w-72', children }) {
  return (
    <div
      className={`absolute top-full pt-1 z-50 ${align === 'right' ? 'right-0' : 'left-0'} ${ancho}
        transition-all duration-150 motion-reduce:transition-none
        ${open ? 'visible opacity-100 translate-y-0' : 'invisible opacity-0 -translate-y-1 pointer-events-none'}`}
    >
      <div className="rounded-xl shadow-none p-4 bg-subtle border border-border max-h-[80vh] overflow-y-auto">
        {children}
      </div>
    </div>
  );
}

export function NavbarSuperior({
  currentScreen,
  dashboardSection,
  setCurrentScreen,
  usuario,
  onLogout,
  theme,
  onToggleTheme,
  horaReal,
  estadoMotor = 'DETENIDO',
  onComando,
}) {
  const config = useAppConfig();
  const [openId, setOpenId] = useState(null);
  const [mobileOpen, setMobileOpen] = useState(false);
  const timer = useRef(null);
  const navRef = useRef(null);

  const abrir = (id) => {
    clearTimeout(timer.current);
    setOpenId(id);
  };
  const cerrarConRetraso = () => {
    clearTimeout(timer.current);
    timer.current = setTimeout(() => setOpenId(null), 150);
  };
  const ir = (screen, section) => {
    setCurrentScreen(screen, section);
    setOpenId(null);
    setMobileOpen(false);
  };

  // Cierra con Escape o al tocar fuera (necesario en pantallas táctiles)
  useEffect(() => {
    const esc = (e) => e.key === 'Escape' && (setOpenId(null), setMobileOpen(false));
    const fuera = (e) => navRef.current && !navRef.current.contains(e.target) && setOpenId(null);
    document.addEventListener('keydown', esc);
    document.addEventListener('mousedown', fuera);
    return () => {
      clearTimeout(timer.current);
      document.removeEventListener('keydown', esc);
      document.removeEventListener('mousedown', fuera);
    };
  }, []);

  const esOpcionActiva = (item) =>
    currentScreen === item.screen &&
    (!item.section || item.section === (dashboardSection || 'dashboard-resumen'));

  const opcionesNav = usuario?.rol === 'ROLE_ADMIN' ? [...NAV, SETTINGS_NAV] : NAV;
  const nombre = usuario?.nombre || usuario?.username || 'Usuario';
  const iniciales = String(nombre).slice(0, 2).toUpperCase();

  const botonesMotor = () => (
    <div className="grid grid-cols-3 gap-2">
      <button
        onClick={() => onComando('iniciar', 'EJECUTANDO')}
        disabled={estadoMotor === 'EJECUTANDO'}
        className="flex min-h-10 items-center justify-center gap-1.5 rounded-lg border border-border bg-subtle text-xs font-medium text-main hover:bg-surface-hover disabled:opacity-50 cursor-pointer transition-colors"
      >
        <Play className="h-3.5 w-3.5" /> Iniciar
      </button>
      <button
        onClick={() => onComando('pausar', 'PAUSADO')}
        disabled={estadoMotor !== 'EJECUTANDO'}
        className="flex min-h-10 items-center justify-center gap-1.5 rounded-lg border border-border bg-background text-xs font-medium text-main hover:border-control disabled:opacity-50 cursor-pointer transition-colors"
      >
        <Pause className="h-3.5 w-3.5" /> Pausar
      </button>
      <button
        onClick={() => onComando('reiniciar', 'DETENIDO')}
        className="flex min-h-10 items-center justify-center gap-1.5 rounded-lg border border-border bg-background text-xs font-medium text-main hover:border-control cursor-pointer transition-colors"
      >
        <RotateCcw className="h-3.5 w-3.5" /> Reiniciar
      </button>
    </div>
  );

  return (
    <header ref={navRef} className="sticky top-0 z-50 border-b border-border bg-card">
      {/* Barra superior: siempre visible */}
      <div className="mx-auto flex min-h-16 max-w-[1200px] items-center justify-between px-4 md:px-6 xl:grid xl:grid-cols-[1fr_auto_1fr]">
        {/* IZQUIERDA: logo */}
        <button
          onClick={() => ir('dashboard')}
          className="min-w-0 truncate justify-self-start text-base font-semibold tracking-tight text-main md:text-lg cursor-pointer"
        >
          <span className="flex items-center gap-2">
            {config.logotipo ? (
              <img
                src={config.logotipo}
                alt=""
                className="h-6 w-6 object-contain"
                referrerPolicy="no-referrer"
              />
            ) : (
              <BusFront aria-hidden="true" size={24} strokeWidth={1.5} className="text-focus" />
            )}
            <span className="hidden sm:inline text-sm">
              {config.nombre}
              <span className="text-focus">.</span>
            </span>
          </span>
        </button>

        {/* CENTRO: navegación (solo escritorio) */}
        <nav
          className="relative hidden xl:flex items-center gap-1"
          aria-label="Navegación principal"
          onMouseLeave={cerrarConRetraso}
          onBlur={(event) => {
            if (!event.currentTarget.contains(event.relatedTarget)) setOpenId(null);
          }}
        >
          {opcionesNav.map((n) => (
            <button
              key={n.id}
              id={`nav-trigger-${n.id}`}
              onMouseEnter={() => (n.items ? abrir(n.id) : setOpenId(null))}
              onClick={() => (n.items ? abrir(n.id) : ir(n.screen))}
              onKeyDown={(event) => {
                if (n.items && event.key === 'ArrowDown') {
                  event.preventDefault();
                  abrir(n.id);
                  requestAnimationFrame(() =>
                    document.querySelector(`#nav-desktop-panel-${n.id} button`)?.focus(),
                  );
                }
              }}
              aria-expanded={n.items ? openId === n.id : undefined}
              aria-controls={n.items ? `nav-desktop-panel-${n.id}` : undefined}
              className={`flex items-center gap-1.5 rounded-lg px-3 py-2 text-sm cursor-pointer ${pantallasDe(n).includes(currentScreen) || openId === n.id ? 'bg-subtle text-main' : 'text-muted hover:bg-subtle hover:text-main'}`}
            >
              {n.label}
              {n.items && (
                <ChevronDown
                  aria-hidden="true"
                  className={`h-3.5 w-3.5 transition-transform ${openId === n.id ? 'rotate-180' : ''}`}
                />
              )}
            </button>
          ))}
          {opcionesNav
            .filter((n) => n.items)
            .map((n) => (
              <div
                key={n.id}
                id={`nav-desktop-panel-${n.id}`}
                aria-labelledby={`nav-trigger-${n.id}`}
                data-open={openId === n.id}
                inert={openId !== n.id}
                onMouseEnter={() => abrir(n.id)}
                className="nav-card-panel"
              >
                <div className="rounded-xl border border-border bg-card p-5 max-h-[calc(100dvh-6rem)] overflow-y-auto">
                  <p className="mb-4 text-sm text-muted">{n.label}</p>
                  <div
                    className="nav-card-grid"
                    style={{
                      gridTemplateColumns: `repeat(${(n.items || [n]).length}, minmax(0, 1fr))`,
                    }}
                  >
                    {(
                      n.items || [
                        {
                          ...n,
                          desc:
                            n.id === 'sim'
                              ? 'Explora la operación y compara escenarios de la terminal.'
                              : 'Administra los catálogos y los parámetros de la terminal.',
                        },
                      ]
                    ).map((it) => {
                      const Icono = it.icon;
                      return (
                        <button
                          key={`${it.screen}-${it.section || ''}`}
                          onClick={() => ir(it.screen, it.section)}
                          aria-current={esOpcionActiva(it) ? 'page' : undefined}
                          className="nav-destination"
                        >
                          <span className="nav-destination-icon" aria-hidden="true">
                            <Icono
                              size={100}
                              strokeWidth={1.25}
                              className="nav-destination-glyph"
                            />
                          </span>
                          <span className="text-xl font-semibold tracking-tight text-main">
                            {it.label}
                          </span>
                          <span className="mt-2 text-sm leading-relaxed text-muted">{it.desc}</span>
                        </button>
                      );
                    })}
                  </div>
                  {n.id === 'sim' && onComando && (
                    <div className="mt-4 border-t border-border pt-4">{botonesMotor()}</div>
                  )}
                </div>
              </div>
            ))}
        </nav>

        {/* DERECHA: reloj, theme toggle, avatar */}
        <div className="flex shrink-0 items-center justify-self-end gap-5">
          <div
            className="hidden sm:flex items-center justify-center shrink-0 min-w-[130px]"
            title="Hora real"
          >
            <div style={{ transform: 'scale(1.6)', transformOrigin: 'center center' }}>
              <Clock horaReal={horaReal} />
            </div>
          </div>

          <div className="flex h-12 w-12 shrink-0 items-center justify-center">
            <div style={{ transform: 'scale(0.9)', transformOrigin: 'center center' }}>
              <ThemeToggle theme={theme} onToggleTheme={onToggleTheme} />
            </div>
          </div>

          <div
            className="relative hidden xl:block"
            onMouseEnter={() => abrir('user')}
            onMouseLeave={cerrarConRetraso}
          >
            <button
              aria-haspopup="true"
              aria-expanded={openId === 'user'}
              aria-label="Menú de usuario"
              className="flex h-9 w-9 items-center justify-center rounded-full border border-border bg-background text-xs font-semibold text-main hover:border-control cursor-pointer transition-colors"
            >
              {iniciales}
            </button>
            <Panel open={openId === 'user'} align="right" ancho="w-56">
              <p className="truncate text-sm font-medium text-main">{nombre}</p>
              <p className="mb-3 text-xs text-muted">Sesión activa</p>
              <button
                onClick={onLogout}
                className="flex w-full items-center gap-2 rounded-lg p-2 text-sm text-muted hover:bg-card hover:text-main transition-colors cursor-pointer"
              >
                <LogOut className="h-4 w-4" /> Cerrar sesión
              </button>
            </Panel>
          </div>

          {/* Reloj móvil fijo — centrado y agrandado al doble, solo visible cuando el menú está abierto */}
          <div
            className={`fixed left-1/2 -translate-x-1/2 top-6 z-[60] xl:hidden transition-all duration-300 pointer-events-none [&>*]:m-0 ${mobileOpen ? 'opacity-100 translate-y-0' : 'opacity-0 -translate-y-2'}`}
          >
            <div style={{ transform: 'scale(2)', transformOrigin: 'center center' }}>
              <Clock horaReal={horaReal} />
            </div>
          </div>

          {/* Hamburguesa / X — un solo botón que transiciona entre ambos estados */}
          <button
            onClick={() => setMobileOpen(!mobileOpen)}
            aria-label={mobileOpen ? 'Cerrar menú de navegación' : 'Abrir menú de navegación'}
            aria-expanded={mobileOpen}
            className="relative z-[60] flex h-12 w-12 shrink-0 items-center justify-center rounded-full xl:hidden cursor-pointer transition-colors hover:bg-background"
          >
            <span className="relative block w-5 h-3.5" aria-hidden="true">
              <span
                className="absolute left-0 top-0 h-0.5 w-5 rounded-sm bg-main transition-[transform,rotate] duration-300 ease-nav-menu"
                style={{ transform: mobileOpen ? 'translateY(6px) rotate(45deg)' : 'none' }}
              />
              <span
                className="absolute left-0 top-1.5 h-0.5 w-5 rounded-sm bg-main transition-[opacity,transform] duration-200 ease-nav-menu"
                style={{
                  opacity: mobileOpen ? 0 : 1,
                  transform: mobileOpen ? 'translateX(-6px)' : 'none',
                }}
              />
              <span
                className="absolute left-0 top-3 h-0.5 w-5 rounded-sm bg-main transition-[transform,rotate] duration-300 ease-nav-menu"
                style={{ transform: mobileOpen ? 'translateY(-6px) rotate(-45deg)' : 'none' }}
              />
            </span>
          </button>
        </div>
      </div>

      {/* MÓVIL: clip-path circle expansion — el nav cubre todo el viewport */}
      <div className="xl:hidden" style={{ pointerEvents: mobileOpen ? 'auto' : 'none' }}>
        <nav
          id="nav-mobile-menu"
          aria-label="Navegación móvil"
          className="fixed inset-0 z-50 flex flex-col justify-start pt-20 overflow-y-auto bg-card"
          style={{
            clipPath: mobileOpen
              ? 'circle(150% at calc(100% - 46px) 46px)'
              : 'circle(0px at calc(100% - 46px) 46px)',
            transition: mobileOpen
              ? 'clip-path 0.65s var(--ease-nav-menu), visibility 0s 0s'
              : 'clip-path 0.65s var(--ease-nav-menu), visibility 0s 0.65s',
            visibility: mobileOpen ? 'visible' : 'hidden',
          }}
        >
          <div className="px-8 space-y-1">
            {opcionesNav
              .flatMap((n) => n.items || [n])
              .map((it) => {
                const Icono = it.icon;
                const activo = esOpcionActiva(it);
                return (
                  <button
                    key={`${it.screen}-${it.section || ''}`}
                    aria-current={activo ? 'page' : undefined}
                    onClick={() => ir(it.screen, it.section)}
                    className={`flex w-full min-h-11 items-center gap-3 rounded-xl px-3 text-sm font-medium cursor-pointer
                    transition-[opacity,transform] duration-200 ease-nav-menu
                    ${activo ? 'bg-selected text-main' : 'text-muted hover:bg-background'}
                    ${mobileOpen ? 'opacity-100 translate-y-0' : 'opacity-0 translate-y-2'}`}
                  >
                    <Icono className="h-5 w-5 shrink-0" /> {it.label}
                  </button>
                );
              })}
            <div
              className={`mt-2 border-t border-border pt-3 transition-[opacity,transform] duration-200 ease-nav-menu
              ${mobileOpen ? 'opacity-100 translate-y-0' : 'opacity-0 translate-y-2'}`}
            >
              <p className="mb-2 px-1 text-xs text-muted">{nombre}</p>
              <button
                onClick={onLogout}
                className="flex min-h-11 w-full items-center gap-3 rounded-xl px-3 text-sm font-medium text-muted hover:bg-background cursor-pointer"
              >
                <LogOut className="h-5 w-5" /> Cerrar sesión
              </button>
            </div>
          </div>
        </nav>
      </div>
    </header>
  );
}
