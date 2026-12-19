-- Una visita con un único abordaje. Los ciclos múltiples requieren emparejar
-- cada inicio con su cierre, por lo que se excluyen de esta vista.
CREATE TEMP VIEW visitas AS
WITH hitos AS (
    SELECT entorno, canal, bus_id_interno, recorrido_id,
           MIN(CASE WHEN tipo = 'LLEGADA_SISTEMA' THEN instante_ms END) AS llegada,
           MIN(CASE WHEN tipo = 'INICIO_SERVICIO' THEN instante_ms END) AS inicio,
           MIN(CASE WHEN tipo = 'FIN_SERVICIO' THEN instante_ms END) AS fin,
           MIN(CASE WHEN tipo = 'SALIDA_SISTEMA' THEN instante_ms END) AS salida
    FROM tbl_rfid_recibidas
    WHERE aplicada = 1 AND anomalia IS NULL
      AND bus_id_interno IS NOT NULL AND recorrido_id IS NOT NULL
      AND (tipo IN ('LLEGADA_SISTEMA', 'SALIDA_SISTEMA')
           OR (tipo IN ('INICIO_SERVICIO', 'FIN_SERVICIO') AND fase = 'ABORDAJE'))
    GROUP BY entorno, canal, bus_id_interno, recorrido_id
    HAVING COUNT(*) = 4 AND COUNT(DISTINCT tipo) = 4
)
SELECT * FROM hitos
WHERE llegada <= inicio AND inicio <= fin AND fin <= salida;
