-- En esta jornada, 7 identifica ida y 8 regreso. Cada visita exterior
-- tiene un par de eventos y se mide por separado de la terminal.
WITH intercambios AS (
    SELECT CASE id_lector WHEN 7 THEN 'Ida' WHEN 8 THEN 'Regreso' END AS sentido,
           MAX(CASE WHEN tipo = 'FIN_INTERCAMBIO_EXTERIOR' THEN instante_ms END)
         - MIN(CASE WHEN tipo = 'INICIO_INTERCAMBIO_EXTERIOR' THEN instante_ms END) AS duracion_ms
    FROM tbl_rfid_recibidas
    WHERE entorno = 'PRUEBA' AND canal = 'observacion-20261106'
      AND aplicada = 1 AND anomalia IS NULL AND id_lector IN (7, 8)
      AND bus_id_interno IS NOT NULL AND recorrido_id IS NOT NULL
      AND tipo IN ('INICIO_INTERCAMBIO_EXTERIOR', 'FIN_INTERCAMBIO_EXTERIOR')
    GROUP BY id_lector, bus_id_interno, recorrido_id
    HAVING COUNT(*) = 2 AND COUNT(DISTINCT tipo) = 2
)
SELECT sentido, COUNT(*) AS visitas,
       ROUND(AVG(duracion_ms) / 1000.0, 2) AS media_s,
       ROUND(MAX(duracion_ms) / 1000.0, 2) AS maximo_s
FROM intercambios
WHERE duracion_ms >= 0
GROUP BY sentido
ORDER BY sentido;
