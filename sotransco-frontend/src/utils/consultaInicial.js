// Un cambio de filtros o un desmontaje puede cancelar la carga antes de que empiece.
export function programarConsulta(consultar) {
  let cancelada = false;
  queueMicrotask(() => {
    if (!cancelada) consultar();
  });
  return () => {
    cancelada = true;
  };
}
