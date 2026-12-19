const fmt = (x) =>
  Number.isFinite(x) ? x.toLocaleString('es-SV', { maximumFractionDigits: 3 }) : 'No evaluable';
const estado = (x) =>
  ({
    CUMPLE_METAS: 'Cumple las metas del ensayo',
    SUPERA_METAS: 'Supera las metas del ensayo',
    NO_EVALUABLE: 'Evidencia incompleta',
  })[x];
export function MetasBloqueo53C() {
  return (
    <section className="lj-panel lj-stack">
      <h3>Metas predeterminadas · bloqueo exterior 53C</h3>
      <div className="lj-table">
        <table>
          <thead>
            <tr>
              <th>Indicador</th>
              <th>Meta experimental</th>
            </tr>
          </thead>
          <tbody>
            <tr>
              <td>Bloqueo por intercambio</td>
              <td>Hasta 60 segundos inclusive. Alerta solo si supera 60 segundos.</td>
            </tr>
            <tr>
              <td>Bloqueo acumulado por carril</td>
              <td>
                Número de intercambios × 60 segundos. Cinco intercambios: presupuesto de cinco
                minutos.
              </td>
            </tr>
            <tr>
              <td>Intercambios dentro de la meta</td>
              <td>
                Al menos 80 %. Con cinco intercambios, al menos cuatro deben durar 60 segundos o
                menos.
              </td>
            </tr>
            <tr>
              <td>Cumplimiento del carril</td>
              <td>
                Debe cumplir el presupuesto y el 80 %, con intervalos completos. IDA y REGRESO se
                evalúan por separado.
              </td>
            </tr>
          </tbody>
        </table>
      </div>
      <p>
        Condición declarada: el intercambio bloquea completamente su carril. Para pruebas se asume
        una jornada de demostración completa; las fichas no acreditan el total real del día. Se
        conservan las observaciones originales y no se duplican registros.
      </p>
      <p className="lj-muted">
        Metas provisionales para evaluación experimental. Requieren calibración y validación con
        datos coordinados de la terminal antes de sustentar decisiones operativas. La correcta
        aplicación de las fórmulas y los resultados numéricos deben comprobarse por separado.
      </p>
    </section>
  );
}
export function EvaluacionBloqueo53C({ datos }) {
  if (!datos?.carriles?.length) return null;
  return (
    <section className="lj-panel lj-stack">
      <h2>Bloqueo del tráfico exterior · evaluación experimental 53C</h2>
      <p>{datos.alcance}</p>
      <p>
        {datos.cobertura} {datos.supuesto}
      </p>
      <div className="lj-stats">
        <article className="lj-stat">
          <span>Bloqueo acumulado conjunto</span>
          <strong>
            {fmt(datos.minutosCarrilBloqueados)} <small>minutos-carril</small>
          </strong>
          <p>Suma de carriles independientes, no duración de un bloqueo único.</p>
        </article>
        <article className="lj-stat">
          <span>Metas por carril</span>
          <strong>60 s · 80 %</strong>
          <p>Presupuesto: 60 segundos por intercambio registrado.</p>
        </article>
      </div>
      <div className="lj-table">
        <table>
          <caption>Cada carril debe cumplir ambas metas; uno no compensa al otro</caption>
          <thead>
            <tr>
              <th>Carril</th>
              <th>Intercambios</th>
              <th>Bloqueo / presupuesto</th>
              <th>Dentro de 60 s</th>
              <th>Resultado</th>
            </tr>
          </thead>
          <tbody>
            {datos.carriles.map((c) => (
              <tr key={c.lector}>
                <td>
                  {c.sentido}
                  <small>Lector {c.lector}</small>
                </td>
                <td>
                  {c.intercambios}
                  <small>
                    {c.evaluables} evaluables · {c.incompletos} incompletos
                  </small>
                </td>
                <td>
                  {fmt(c.bloqueoSegundos / 60)} / {fmt(c.presupuestoSegundos / 60)} min
                  <small>
                    {c.cumplePresupuesto === null
                      ? 'No evaluable'
                      : c.cumplePresupuesto
                        ? 'Presupuesto cumplido'
                        : 'Presupuesto superado'}
                  </small>
                </td>
                <td>
                  {c.dentroMeta} / {c.evaluables} · {fmt(c.cumplimientoPorcentaje)} %
                  <small>{c.superanMeta} superan 60 s · objetivo ≥80 %</small>
                </td>
                <td>{estado(c.estado)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="lj-table">
        <table>
          <caption>Duraciones y excesos · segundos</caption>
          <thead>
            <tr>
              <th>Carril</th>
              <th>Media</th>
              <th>Desviación</th>
              <th>Máximo</th>
              <th>Exceso individual acumulado</th>
            </tr>
          </thead>
          <tbody>
            {datos.carriles.map((c) => (
              <tr key={c.lector}>
                <td>
                  {c.sentido} · {c.lector}
                </td>
                <td>{fmt(c.duracionSegundos.media)}</td>
                <td>{fmt(c.duracionSegundos.desviacion)}</td>
                <td>{fmt(c.duracionSegundos.maximo)}</td>
                <td>{fmt(c.excesoIndividualSegundos)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <details>
        <summary>Comprobar cada intercambio contra los 60 segundos</summary>
        <div className="lj-table">
          <table>
            <thead>
              <tr>
                <th>Recorrido</th>
                <th>Carril</th>
                <th>Duración</th>
                <th>Exceso</th>
                <th>Evaluación</th>
              </tr>
            </thead>
            <tbody>
              {datos.intercambios.map((v) => (
                <tr key={v.id}>
                  <td>
                    {v.recorrido}
                    <small>Lecturas: {v.lecturas.join(', ')}</small>
                  </td>
                  <td>
                    {v.sentido} · {v.lector}
                  </td>
                  <td>{fmt(v.segundos)} s</td>
                  <td>{fmt(v.excesoSegundos)} s</td>
                  <td>
                    {v.estado === 'SUPERA_META'
                      ? 'Alerta: bloqueo mayor de 60 s'
                      : v.estado === 'DENTRO_META'
                        ? 'Dentro de la meta'
                        : 'No evaluable'}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
      <p className="lj-muted">{datos.metodo}</p>
    </section>
  );
}
