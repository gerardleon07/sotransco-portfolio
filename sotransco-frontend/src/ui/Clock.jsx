import { useMemo } from 'react';
import { useAppConfig } from '../hooks/useAppConfig.js';

function Digit({ value, className }) {
  // Forzar re-render cuando cambia el valor para disparar la animación CSS
  return (
    <div className={`first ${className || ''}`}>
      <div className="number" key={value}>
        {value}
      </div>
    </div>
  );
}

export function Clock({ horaReal }) {
  const config = useAppConfig();
  const parts = useMemo(() => {
    const values = new Intl.DateTimeFormat(config.idioma, {
      timeZone: config.zonaHoraria,
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit',
      hourCycle: 'h23',
      numberingSystem: 'latn',
    }).formatToParts(horaReal);
    const part = (type) => values.find((v) => v.type === type).value;
    const h = part('hour'),
      m = part('minute'),
      s = part('second');
    return {
      h1: h[0],
      h2: h[1],
      m1: m[0],
      m2: m[1],
      s1: s[0],
      s2: s[1],
    };
  }, [horaReal, config.idioma, config.zonaHoraria]);

  return (
    <div
      className="clock"
      aria-label={`Hora real: ${parts.h1}${parts.h2}:${parts.m1}${parts.m2}:${parts.s1}${parts.s2}`}
    >
      {/* Horas */}
      <div className="hours">
        <Digit value={parts.h1} />
        <Digit value={parts.h2} className="second" />
      </div>
      <div className="tick">:</div>

      {/* Minutos */}
      <div className="minutes">
        <Digit value={parts.m1} />
        <Digit value={parts.m2} className="second" />
      </div>
      <div className="tick">:</div>

      {/* Segundos */}
      <div className="seconds">
        <Digit value={parts.s1} />
        <Digit value={parts.s2} className="second infinite" />
      </div>
    </div>
  );
}
