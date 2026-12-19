import { programarConsulta } from '../../utils/consultaInicial.js';
import { useCallback, useEffect, useRef, useState } from 'react';
import { solicitarOperacion, validarCatalogos, validarEstado } from './operacionService.js';

export function useOperacionSimulada() {
  const [vista, setVista] = useState({ estado: null, catalogos: null, actualizado: null });
  const [consultando, setConsultando] = useState(true);
  const [enviando, setEnviando] = useState(false);
  const [errorConexion, setErrorConexion] = useState('');
  const [aviso, setAviso] = useState(null);
  const [sincronizado, setSincronizado] = useState(false);
  const vida = useRef(null);
  const ultimo = useRef({ estado: null, catalogos: null });
  const seguro = useRef(false);
  const bloqueo = useRef(false);
  const secuencia = useRef(0);
  const timer = useRef(null);
  const lectura = useRef(null);
  const escritura = useRef(null);

  const actualizar = useCallback(async function consultar(recargarCatalogo = false) {
    const ciclo = vida.current;
    if (!ciclo || bloqueo.current) return false;
    clearTimeout(timer.current);
    lectura.current?.abort();
    const turno = ++secuencia.current;
    const controller = new AbortController();
    lectura.current = controller;
    setConsultando(true);
    const vigente = () =>
      vida.current === ciclo && secuencia.current === turno && !controller.signal.aborted;
    try {
      // Estado operativo, ubicaciones y acciones provienen de una única instantánea.
      const estado = validarEstado(
        await solicitarOperacion('/api/simulacion/estado', { signal: controller.signal }),
      );
      let catalogos = ultimo.current.catalogos;
      if (recargarCatalogo || !catalogos || ultimo.current.estado?.sesionId !== estado.sesionId) {
        catalogos = validarCatalogos(
          await solicitarOperacion('/api/telemetria/catalogos', { signal: controller.signal }),
        );
      }
      if (!vigente()) return false;
      if (ultimo.current.estado && ultimo.current.estado.sesionId !== estado.sesionId) {
        setAviso({
          tipo: 'exito',
          texto: 'La sesión cambió. Se muestran los datos de la sesión actual.',
        });
      }
      ultimo.current = { estado, catalogos };
      setVista({ estado, catalogos, actualizado: new Date() });
      setErrorConexion('');
      seguro.current = true;
      setSincronizado(true);
      return true;
    } catch (error) {
      if (vigente()) {
        seguro.current = false;
        setSincronizado(false);
        setErrorConexion(error.message || 'No se pudo actualizar la operación.');
      }
      return false;
    } finally {
      if (vigente()) {
        lectura.current = null;
        setConsultando(false);
        timer.current = setTimeout(() => consultar(false), document.hidden ? 5000 : 1000);
      }
    }
  }, []);

  useEffect(() => {
    const ciclo = {};
    vida.current = ciclo;
    const cancelarInicio = programarConsulta(() => actualizar(true));
    const alVolver = () => {
      if (!document.hidden) actualizar(false);
    };
    document.addEventListener('visibilitychange', alVolver);
    return () => {
      if (vida.current === ciclo) vida.current = null;
      cancelarInicio();
      clearTimeout(timer.current);
      lectura.current?.abort();
      escritura.current?.abort();
      document.removeEventListener('visibilitychange', alVolver);
    };
  }, [actualizar]);

  const enviar = useCallback(
    async (ruta, cuerpo, textoExito) => {
      const ciclo = vida.current;
      const previo = ultimo.current.estado;
      if (!ciclo || bloqueo.current) return { ok: false };
      if (!seguro.current || !previo) {
        setAviso({ tipo: 'error', texto: 'Actualiza el estado antes de enviar otra acción.' });
        return { ok: false };
      }
      const reiniciar = cuerpo.accion === 'reiniciar';
      if (previo.requiereReinicio && !reiniciar) {
        setAviso({ tipo: 'error', texto: 'El motor solicita una nueva sesión para continuar.' });
        return { ok: false };
      }
      if (ruta.endsWith('/registro')) {
        if (cuerpo.sesionId !== previo.sesionId || previo.estadoMotor !== 'EJECUTANDO') {
          setAviso({
            tipo: 'error',
            texto: 'La sesión cambió o está detenida. Revisa su estado antes de operar.',
          });
          return { ok: false };
        }
        const acciones = previo.accionesDisponibles[cuerpo.idAutobus] || [];
        if (cuerpo.eventoLogico !== 'LLEGADA_BUS' && !acciones.includes(cuerpo.eventoLogico)) {
          setAviso({ tipo: 'error', texto: 'La acción ya no está disponible para esa unidad.' });
          return { ok: false };
        }
      }
      bloqueo.current = true;
      seguro.current = false;
      setEnviando(true);
      setSincronizado(false);
      setConsultando(false);
      setAviso(null);
      ++secuencia.current;
      clearTimeout(timer.current);
      lectura.current?.abort();
      const controller = new AbortController();
      escritura.current = controller;
      let resultado = { ok: false };
      try {
        const estado = validarEstado(
          await solicitarOperacion(ruta, { cuerpo, signal: controller.signal }),
        );
        if (vida.current !== ciclo) return resultado;
        // Una escritura confirmada puede mostrarse, pero no se habilita la siguiente
        // hasta releer el estado. Un GET anterior no puede sobrescribir este resultado.
        ultimo.current = { ...ultimo.current, estado };
        setVista({ ...ultimo.current, actualizado: new Date() });
        setAviso({ tipo: 'exito', texto: textoExito });
        resultado = { ok: true, estado };
      } catch (error) {
        if (vida.current === ciclo) {
          const incierto = !error.status || error.status >= 500 || error.status < 400;
          setAviso({
            tipo: 'error',
            texto: incierto
              ? `${error.message} La acción podría haberse aplicado. Se consultará el estado; no se reenviará automáticamente.`
              : error.message,
          });
        }
      } finally {
        if (vida.current === ciclo) {
          escritura.current = null;
          bloqueo.current = false;
          setEnviando(false);
          await actualizar(reiniciar);
        }
      }
      return resultado;
    },
    [actualizar],
  );

  const comando = (accion) =>
    enviar(
      '/api/simulacion/comando',
      { accion },
      accion === 'reiniciar'
        ? 'Nueva sesión creada. Pulsa Iniciar cuando estés listo.'
        : accion === 'pausar'
          ? 'Simulación pausada.'
          : 'Simulación en ejecución.',
    );
  const registrar = (cuerpo, textoExito) => enviar('/api/simulacion/registro', cuerpo, textoExito);
  return {
    ...vista,
    consultando,
    enviando,
    errorConexion,
    aviso,
    sincronizado,
    actualizar,
    comando,
    registrar,
  };
}
