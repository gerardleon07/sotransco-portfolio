import { useCallback, useEffect, useState } from 'react';

function getInitialTheme() {
  if (typeof window === 'undefined') return 'dark';

  try {
    const savedTheme = localStorage.getItem('theme');
    if (savedTheme === 'dark' || savedTheme === 'light') return savedTheme;
  } catch {
    // El tema oscuro de marca sigue disponible si el almacenamiento se bloquea.
  }

  return 'dark';
}

export function useTheme() {
  const [theme, setTheme] = useState(getInitialTheme);

  useEffect(() => {
    const root = document.documentElement;
    root.classList.toggle('dark', theme === 'dark');
    root.classList.toggle('light', theme === 'light');

    const themeColor = document.querySelector('meta[name="theme-color"]');
    const colorScheme = document.querySelector('meta[name="color-scheme"]');
    if (themeColor) {
      themeColor.content = getComputedStyle(root).getPropertyValue('--background').trim();
    }
    if (colorScheme) colorScheme.content = theme;

    try {
      localStorage.setItem('theme', theme);
    } catch {
      // El cambio visual funciona aunque no se pueda persistir la preferencia.
    }
  }, [theme]);

  const toggleTheme = useCallback(() => {
    setTheme((current) => (current === 'dark' ? 'light' : 'dark'));
  }, []);

  return { theme, setTheme, toggleTheme };
}
