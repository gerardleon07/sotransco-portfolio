import { apiFetch } from '../api/http';
import React, { useEffect, useId, useRef, useState } from 'react';
import { Radio, Send, ChevronDown, ChevronUp } from 'lucide-react';

const API = (import.meta.env.VITE_API_URL || 'http://localhost:8080').replace(/\/+$/, '');

const inputCls =
  'w-full min-h-10 bg-background border border-control ' +
  'p-2 rounded-lg text-main focus:outline-none focus:border-focus ' +
  'disabled:opacity-50';

const normalizar = (valor) =>
  String(valor ?? '')
    .trim()
    .toLowerCase();

function resolverOpcion(opciones, texto) {
  const consulta = normalizar(texto);
  if (!consulta) return null;

  // El identificador tiene prioridad sobre placa o etiqueta.
  const porId = opciones.filter((o) => normalizar(o.id) === consulta);
  if (porId.length === 1) return porId[0];
  if (porId.length > 1) return null;

  const coincidencias = opciones.filter((o) =>
    [o.label, ...(o.aliases || [])].some((valor) => normalizar(valor) === consulta),
  );

  return coincidencias.length === 1 ? coincidencias[0] : null;
}

function SelectorBuscable({ label, opciones, value, onChange, disabled, placeholder }) {
  const id = useId();
  const listaRef = useRef(null);
  const [abierto, setAbierto] = useState(false);
  const [mostrarTodas, setMostrarTodas] = useState(false);
  const [activo, setActivo] = useState(0);

  const consulta = normalizar(value);
  const filtradas = mostrarTodas
    ? opciones
    : opciones.filter(
        (o) =>
          normalizar(o.label).includes(consulta) ||
          (o.aliases || []).some((a) => normalizar(a).includes(consulta)),
      );

  const visible = abierto && !disabled;
  const indice = Math.min(activo, Math.max(0, filtradas.length - 1));
  const elegida = resolverOpcion(opciones, value);

  useEffect(() => {
    if (visible) {
      listaRef.current?.children[indice]?.scrollIntoView({
        block: 'nearest',
      });
    }
  }, [indice, visible]);

  const seleccionar = (opcion) => {
    onChange(opcion.label);
    setAbierto(false);
  };

  const manejarTeclado = (event) => {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      if (!abierto) {
        setAbierto(true);
        setMostrarTodas(true);
        setActivo(0);
      } else {
        const cambio = event.key === 'ArrowDown' ? 1 : -1;
        setActivo(Math.max(0, Math.min(filtradas.length - 1, indice + cambio)));
      }
    } else if (event.key === 'Enter' && abierto) {
      event.preventDefault();
      if (filtradas[indice]) seleccionar(filtradas[indice]);
    } else if (event.key === 'Escape') {
      event.preventDefault();
      setAbierto(false);
    }
  };

  return (
    <div
      className="relative"
      onBlur={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget)) {
          setAbierto(false);
          if (elegida) onChange(elegida.label);
        }
      }}
    >
      <label htmlFor={id} className="block text-muted mb-1">
        {label}
      </label>

      <div className="flex gap-1">
        <input
          id={id}
          role="combobox"
          aria-autocomplete="list"
          aria-expanded={visible}
          aria-controls={`${id}-lista`}
          aria-activedescendant={
            visible && filtradas[indice] ? `${id}-opcion-${indice}` : undefined
          }
          aria-describedby={`${id}-ayuda`}
          autoComplete="off"
          value={value}
          disabled={disabled}
          placeholder={placeholder}
          className={inputCls}
          onFocus={() => {
            setAbierto(true);
            setMostrarTodas(Boolean(elegida));
            setActivo(0);
          }}
          onChange={(event) => {
            onChange(event.target.value);
            setMostrarTodas(false);
            setAbierto(true);
            setActivo(0);
          }}
          onKeyDown={manejarTeclado}
          required
        />

        <button
          type="button"
          disabled={disabled}
          aria-label={`Mostrar opciones de ${label}`}
          aria-expanded={visible}
          aria-controls={`${id}-lista`}
          className="px-3 rounded-lg border border-border
                     bg-background text-main disabled:opacity-50"
          onClick={() => {
            setMostrarTodas(true);
            setActivo(0);
            setAbierto((anterior) => !anterior);
          }}
        >
          <ChevronDown size={16} />
        </button>
      </div>

      {visible && (
        <div
          className="absolute z-30 mt-1 w-full rounded-lg border
                        border-control bg-subtle shadow-none"
        >
          <div
            id={`${id}-lista`}
            ref={listaRef}
            role="listbox"
            aria-label={label}
            className="max-h-48 overflow-y-auto"
          >
            {filtradas.map((opcion, i) => (
              <button
                key={opcion.id}
                id={`${id}-opcion-${i}`}
                type="button"
                role="option"
                aria-selected={elegida?.id === opcion.id}
                tabIndex={-1}
                onMouseDown={(event) => event.preventDefault()}
                onMouseEnter={() => setActivo(i)}
                onClick={() => seleccionar(opcion)}
                className={`block w-full p-3 text-left whitespace-normal
                  break-words text-main ${indice === i ? 'bg-selected' : 'hover:bg-surface-hover'}`}
              >
                {opcion.label}
              </button>
            ))}
          </div>

          {filtradas.length === 0 && (
            <p role="status" className="p-3 text-muted">
              No hay coincidencias.
            </p>
          )}
        </div>
      )}

      <p id={`${id}-ayuda`} className="mt-1 text-muted">
        {value && !elegida
          ? 'Selecciona una coincidencia o escribe un ID exacto.'
          : 'Escribe para buscar o abre la lista.'}
      </p>
    </div>
  );
}

async function leerRespuesta(response) {
  const texto = await response.text();
  let datos = null;

  try {
    datos = texto ? JSON.parse(texto) : null;
  } catch {
    // El servidor puede devolver HTML cuando falla.
  }

  if (!response.ok) {
    const detalle = datos?.mensaje || datos?.message || datos?.error;
    throw new Error(`HTTP ${response.status}: ${detalle || 'No se pudo completar la solicitud.'}`);
  }

  return datos;
}

export function EventInjector({ embedded = false, sesionId, habilitado = false, onRegistrado }) {
  const [isOpen, setIsOpen] = useState(embedded);
  const [loading, setLoading] = useState(false);
  const enviandoRef = useRef(false);
  const [message, setMessage] = useState({ text: '', isError: false });
  const [catalogos, setCatalogos] = useState({ autobuses: [], andenes: [] });
  const [cargando, setCargando] = useState(true);
  const [errorCatalogo, setErrorCatalogo] = useState('');
  const [recarga, setRecarga] = useState(0);
  const [textoBus, setTextoBus] = useState('');
  const [textoAnden, setTextoAnden] = useState('');
  const [form, setForm] = useState({
    eventoLogico: 'LLEGADA_BUS',
  });

  useEffect(() => {
    const controller = new AbortController();

    async function cargar() {
      setCargando(true);
      setErrorCatalogo('');

      try {
        const response = await apiFetch(`${API}/api/telemetria/catalogos`, {
          signal: controller.signal,
          cache: 'no-store',
        });
        const datos = await leerRespuesta(response);

        if (!Array.isArray(datos?.autobuses) || !Array.isArray(datos?.andenes)) {
          throw new Error('El servidor devolvió un catálogo inválido.');
        }

        if (!controller.signal.aborted) setCatalogos(datos);
      } catch (error) {
        if (!controller.signal.aborted) {
          setCatalogos({ autobuses: [], andenes: [] });
          setErrorCatalogo(error.message);
        }
      } finally {
        if (!controller.signal.aborted) setCargando(false);
      }
    }

    cargar();
    return () => controller.abort();
  }, [recarga]);

  const autobuses = catalogos.autobuses.map((bus) => ({
    id: bus.id,
    label: [bus.nombre !== bus.id ? bus.nombre : null, bus.id, bus.placa, bus.ramal]
      .filter(Boolean)
      .join(' · '),
    aliases: [bus.placa],
  }));

  const andenes = catalogos.andenes.map((anden) => ({
    id: anden.idAnden,
    label: [
      anden.nombre !== anden.idAnden ? anden.nombre : null,
      anden.idAnden,
      `Lector ${anden.idLector}`,
    ]
      .filter(Boolean)
      .join(' · '),
    aliases: [],
  }));

  const autobus = resolverOpcion(autobuses, textoBus);
  const anden = resolverOpcion(andenes, textoAnden);
  const bloqueado = loading || cargando || Boolean(errorCatalogo);
  const puedeEnviar = !bloqueado && habilitado && Boolean(sesionId && autobus && anden);

  const enviarEvento = async (event) => {
    event.preventDefault();
    if (enviandoRef.current) return;

    if (!puedeEnviar) {
      setMessage({
        text: 'Selecciona un autobús y un andén válidos del catálogo.',
        isError: true,
      });
      return;
    }

    enviandoRef.current = true;
    setLoading(true);
    setMessage({ text: '', isError: false });

    try {
      const response = await apiFetch(`${API}/api/simulacion/registro`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Accept: 'application/json',
        },
        body: JSON.stringify({
          idAutobus: autobus.id,
          idAnden: anden.id,
          sesionId,
          eventoLogico: form.eventoLogico,
        }),
      });

      await leerRespuesta(response);
      onRegistrado?.();
      setMessage({
        text: 'Lectura guardada exclusivamente en la sesión simulada.',
        isError: false,
      });
    } catch (error) {
      setMessage({
        text: `No se completó la solicitud. ${error.message}`,
        isError: true,
      });
    } finally {
      enviandoRef.current = false;
      setLoading(false);
    }
  };

  return (
    <div
      className={
        embedded
          ? 'w-full bg-card border border-border rounded-xl'
          : 'fixed bottom-4 right-4 z-50 w-80 max-w-[calc(100vw-2rem)] bg-card border border-border rounded-xl shadow-none'
      }
    >
      <button
        type="button"
        onClick={() => !embedded && setIsOpen((anterior) => !anterior)}
        disabled={embedded}
        className="w-full p-4 flex items-center justify-between text-main"
      >
        <span className="flex items-center gap-2 font-semibold text-sm">
          <Radio size={16} className="text-focus" />
          Inyector manual RFID
        </span>
        {!embedded && (isOpen ? <ChevronUp size={16} /> : <ChevronDown size={16} />)}
      </button>

      {(embedded || isOpen) && (
        <form onSubmit={enviarEvento} className="p-4 pt-0 space-y-3 text-xs">
          <div className="flex items-center justify-between gap-2 text-muted">
            <span>{cargando ? 'Cargando catálogos…' : 'Unidades y andenes registrados'}</span>
            <button
              type="button"
              disabled={loading || cargando}
              onClick={() => setRecarga((anterior) => anterior + 1)}
              className="underline disabled:opacity-50"
            >
              Actualizar
            </button>
          </div>

          {errorCatalogo && (
            <p role="alert" className="text-negative">
              {errorCatalogo}
            </p>
          )}

          {!cargando && !errorCatalogo && (!autobuses.length || !andenes.length) && (
            <p role="status" className="text-warning">
              {!autobuses.length ? 'No hay autobuses registrados. ' : ''}
              {!andenes.length ? 'No hay andenes configurados.' : ''}
            </p>
          )}

          <SelectorBuscable
            label="Autobús"
            opciones={autobuses}
            value={textoBus}
            onChange={setTextoBus}
            disabled={bloqueado}
            placeholder="Buscar por ID o placa"
          />

          <SelectorBuscable
            label="Andén"
            opciones={andenes}
            value={textoAnden}
            onChange={setTextoAnden}
            disabled={bloqueado}
            placeholder="Buscar por identificador"
          />

          <label className="block text-muted">
            Evento lógico
            <select
              className={`${inputCls} mt-1`}
              value={form.eventoLogico}
              disabled={loading}
              onChange={(e) => setForm({ ...form, eventoLogico: e.target.value })}
            >
              {[
                'LLEGADA_BUS',
                'FIN_DESEMBARQUE',
                'FIN_ABORDAJE',
                'FIN_INTERCAMBIO_PASAJEROS',
                'DESPACHO',
              ].map((evento) => (
                <option key={evento} value={evento}>
                  {evento}
                </option>
              ))}
            </select>
          </label>

          <p className="text-muted">La lectura usa el tiempo actual del simulador.</p>
          {!habilitado && <p className="text-warning">Inicia la simulación para transmitir.</p>}

          {message.text && (
            <p
              role={message.isError ? 'alert' : 'status'}
              className={`p-3 rounded-lg ${
                message.isError
                  ? 'bg-negative-soft text-negative'
                  : 'bg-positive-soft text-positive'
              }`}
            >
              {message.text}
            </p>
          )}

          <button
            type="submit"
            disabled={!puedeEnviar}
            className="w-full min-h-11 bg-brand-red text-on-brand font-semibold
                       rounded-lg flex items-center justify-center gap-2
                       hover:bg-login-accent-hover disabled:opacity-50"
          >
            <Send size={16} />
            {loading ? 'Enviando…' : 'Transmitir registro'}
          </button>
        </form>
      )}
    </div>
  );
}
