SELECT recorrido_id,
       (inicio - llegada) / 60000.0 AS previo_min,
       (fin - inicio) / 60000.0 AS abordaje_min,
       (salida - fin) / 60000.0 AS posterior_min,
       (salida - llegada) / 60000.0 AS total_min
FROM visitas
WHERE entorno = 'PRUEBA' AND canal = 'tesis-2026'
ORDER BY llegada, recorrido_id;
