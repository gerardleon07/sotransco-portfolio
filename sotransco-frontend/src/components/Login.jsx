import { apiJSON, guardarSesion } from '../api/http';
// src/components/Login.jsx
import { useRef, useState } from 'react';
import { BusFront, CircleAlert, Eye, EyeOff } from 'lucide-react';
import { useAppConfig } from '../hooks/useAppConfig';
import { ThemeToggle } from './ThemeToggle';

export default function Login({ onLoginExitoso, theme, onToggleTheme }) {
  const config = useAppConfig();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [cargando, setCargando] = useState(false);
  const [mostrarError, setMostrarError] = useState(false);
  const [entradaTeclado, setEntradaTeclado] = useState(false);
  const envioEnCurso = useRef(false);
  const recuperacionRef = useRef(null);
  const [mostrarPassword, setMostrarPassword] = useState(false);

  const manejarEnvio = async (e) => {
    e.preventDefault();
    if (envioEnCurso.current) return;
    envioEnCurso.current = true;
    setMostrarError(false);
    setCargando(true);

    try {
      const datosUsuario = await apiJSON('/api/auth/login', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username, password }),
      });
      onLoginExitoso(guardarSesion(datosUsuario));
    } catch (err) {
      setError(
        err.name === 'AbortError'
          ? 'El backend no respondió a tiempo. Intenta de nuevo.'
          : err.message,
      );
      setMostrarError(true);
    } finally {
      envioEnCurso.current = false;
      setCargando(false);
    }
  };

  return (
    <div
      data-error={mostrarError}
      className="sotransco-login min-h-screen supports-[min-height:100dvh]:min-h-dvh bg-background flex flex-col items-center px-4 py-4 [padding-top:max(16px,env(safe-area-inset-top))] [padding-bottom:max(16px,env(safe-area-inset-bottom))] [padding-left:max(16px,env(safe-area-inset-left))] [padding-right:max(16px,env(safe-area-inset-right))] font-sans antialiased text-main"
    >
      <div className="login-toolbar flex w-full shrink-0 justify-end">
        <ThemeToggle theme={theme} onToggleTheme={onToggleTheme} />
      </div>
      <div className="login-card my-auto w-full min-w-0 max-w-md shrink-0 flex flex-col bg-card border border-border rounded-xl [overflow-wrap:anywhere]">
        <div className="text-center">
          <div className="login-brand inline-flex items-center justify-center text-login-focus">
            {config.logotipo ? (
              <img
                src={config.logotipo}
                alt=""
                className="h-12 w-12 object-contain"
                referrerPolicy="no-referrer"
              />
            ) : (
              <BusFront aria-hidden="true" size={32} strokeWidth={1.5} />
            )}
          </div>
          <h1 className="text-2xl sm:text-3xl font-semibold text-main tracking-tight">
            {config.nombre}
          </h1>
          <p className="login-subtitle mt-2 text-sm text-login-muted">
            Sistema Integrado de Control de Telemetría
          </p>
        </div>

        {config.mantenimiento && (
          <p role="status" className="text-sm text-muted">
            Sistema en mantenimiento. Acceso disponible solo para administradores.
          </p>
        )}
        <form
          className="login-form min-w-0"
          onSubmit={manejarEnvio}
          onKeyDownCapture={() => setEntradaTeclado(true)}
          onPointerDownCapture={() => setEntradaTeclado(false)}
          data-input={entradaTeclado ? 'keyboard' : 'pointer'}
          aria-busy={cargando}
          aria-describedby={mostrarError ? 'login-error' : undefined}
        >
          <div className="login-feedback" data-visible={mostrarError} aria-hidden={!mostrarError}>
            <div className="login-feedback__clip">
              <div
                id="login-error"
                role={mostrarError ? 'alert' : undefined}
                className="login-error min-w-0 bg-login-error-surface border border-login-error-border text-login-error text-sm rounded-xl flex items-start gap-2"
              >
                <CircleAlert aria-hidden="true" size={20} className="shrink-0" />
                <p className="min-w-0 [overflow-wrap:anywhere] font-medium">{error}</p>
              </div>
            </div>
          </div>
          <div className="login-form-content flex min-w-0 flex-col">
            <div className="login-fields grid min-w-0">
              <div className="login-field">
                <input
                  id="username"
                  name="username"
                  autoComplete="username"
                  autoCapitalize="none"
                  autoCorrect="off"
                  spellCheck={false}
                  type="text"
                  required
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                  placeholder=" "
                  className="login-field__input"
                />
                <label htmlFor="username" className="login-field__label">
                  Identificador o Usuario
                </label>
              </div>

              <div className="login-field login-field--password">
                <input
                  id="password"
                  name="password"
                  autoComplete="current-password"
                  autoCapitalize="none"
                  autoCorrect="off"
                  spellCheck={false}
                  type={mostrarPassword ? 'text' : 'password'}
                  required
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder=" "
                  className="login-field__input"
                />
                <label htmlFor="password" className="login-field__label">
                  Contraseña
                </label>
                <button
                  type="button"
                  className="login-password-toggle"
                  aria-label={mostrarPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}
                  aria-pressed={mostrarPassword}
                  aria-controls="password"
                  onClick={() => setMostrarPassword((visible) => !visible)}
                >
                  {mostrarPassword ? (
                    <EyeOff aria-hidden="true" size={20} />
                  ) : (
                    <Eye aria-hidden="true" size={20} />
                  )}
                </button>
              </div>
            </div>

            <div>
              <button
                type="submit"
                disabled={cargando}
                aria-label={cargando ? 'Verificando Firma...' : 'Ingresar al Panel'}
                className="login-button bg-brand-red enabled:hover:bg-login-accent-hover enabled:active:bg-login-accent-active disabled:bg-login-accent-disabled w-full min-w-0 min-h-12 text-login-on-accent font-semibold py-3.5 px-4 rounded-lg focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-login-focus disabled:cursor-not-allowed text-base cursor-pointer"
              >
                <span className="login-button__state" data-visible={!cargando} aria-hidden="true">
                  Ingresar al Panel
                </span>
                <span className="login-button__state" data-visible={cargando} aria-hidden="true">
                  <span className="login-button__spinner motion-safe:animate-spin shrink-0 inline-block w-5 h-5 border-2 border-login-on-accent border-t-transparent rounded-full" />
                  <span>Verificando Firma...</span>
                </span>
              </button>
            </div>
            <button
              type="button"
              className="min-h-12 w-fit max-w-full self-center px-3 text-sm font-medium text-login-focus underline decoration-transparent underline-offset-4 transition-colors hover:decoration-current focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-login-focus motion-reduce:transition-none cursor-pointer"
              aria-haspopup="dialog"
              aria-controls="login-recovery"
              onClick={() => recuperacionRef.current?.showModal()}
            >
              ¿Olvidaste tu contraseña?
            </button>
          </div>
        </form>

        <div className="login-footer text-center border-t border-border/60">
          <p className="text-xs text-login-muted">
            Acceso restringido a personal autorizado. Las conexiones son auditadas en el servidor.
          </p>
        </div>
      </div>
      <dialog
        ref={recuperacionRef}
        id="login-recovery"
        className="login-recovery m-auto w-[calc(100%-2rem)] max-w-sm max-h-[calc(100dvh-2rem)] overflow-y-auto rounded-xl border border-border bg-card p-6 text-main [overflow-wrap:anywhere]"
        aria-labelledby="login-recovery-title"
        aria-describedby="login-recovery-description"
      >
        <h2 id="login-recovery-title" className="text-xl font-semibold">
          Recuperar contraseña
        </h2>
        <p
          id="login-recovery-description"
          className="mt-4 text-base leading-relaxed text-login-muted"
        >
          Para cambiar tu contraseña, comunícate con el técnico encargado o con tu supervisor.
        </p>
        <button
          type="button"
          autoFocus
          className="mt-6 min-h-12 w-full rounded-lg bg-brand-red px-4 py-3 font-semibold text-login-on-accent hover:bg-login-accent-hover active:bg-login-accent-active focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-login-focus cursor-pointer"
          onClick={() => recuperacionRef.current?.close()}
        >
          Entendido
        </button>
      </dialog>
      <span role="status" className="sr-only">
        {cargando ? 'Verificando Firma...' : ''}
      </span>
    </div>
  );
}
