import { Moon, Sun } from 'lucide-react';

export function ThemeToggle({ theme, onToggleTheme }) {
  const label = theme === 'dark' ? 'Cambiar a tema claro' : 'Cambiar a tema oscuro';
  const isDark = theme === 'dark';

  return (
    <button
      type="button"
      onClick={onToggleTheme}
      aria-label={label}
      title={label}
      className="grid h-12 w-12 shrink-0 place-items-center rounded-lg border border-border bg-card text-main transition-colors duration-150 hover:text-login-focus focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-login-focus motion-reduce:transition-none cursor-pointer"
    >
      <div className="relative w-[22px] h-[22px]">
        {/* Sol - se muestra cuando es claro, se oculta al pasar a oscuro */}
        <Sun
          aria-hidden="true"
          size={22}
          className="absolute inset-0 transition-all duration-300 ease-nav-menu"
          style={{
            opacity: isDark ? 0 : 1,
            transform: isDark ? 'scale(0.5) rotate(90deg)' : 'scale(1) rotate(0deg)',
          }}
        />
        {/* Luna - se muestra cuando es oscuro, se oculta al pasar a claro */}
        <Moon
          aria-hidden="true"
          size={22}
          className="absolute inset-0 transition-all duration-300 ease-nav-menu"
          style={{
            opacity: isDark ? 1 : 0,
            transform: isDark ? 'scale(1) rotate(0deg)' : 'scale(0.5) rotate(-90deg)',
          }}
        />
      </div>
    </button>
  );
}
