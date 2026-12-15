-- Revision de datos historicos anteriores a V2 (solo lectura).
-- Ejecutar sobre una base migrada a V2 antes de validar restricciones NOT VALID
-- o habilitar el flujo de inventario/ventas en staging o produccion.
-- Referencia: docs/DATA_MODEL.md#datos-anteriores-a-v2

-- 1. Resumen general de hallazgos pendientes de conciliacion
SELECT
    (SELECT COUNT(*)
     FROM daily_record
     WHERE cracked_eggs > eggs_total) AS daily_records_cracked_gt_total,
    (SELECT COUNT(*)
     FROM sale_item
     WHERE grade NOT IN ('C', 'B', 'A', 'AA', 'AAA', 'JUMBO', 'UNCLASSIFIED')) AS sale_items_invalid_grade,
    (SELECT COUNT(*)
     FROM sale_item si
     JOIN sale s ON s.id = si.sale_id
     LEFT JOIN (
         SELECT sale_item_id, COALESCE(SUM(quantity), 0) AS allocated_qty
         FROM sale_allocation
         GROUP BY sale_item_id
     ) sa ON sa.sale_item_id = si.id
     WHERE s.status = 'CONFIRMED'
       AND COALESCE(sa.allocated_qty, 0) <> si.units) AS sale_items_unallocated_or_mismatched;

-- 2. Detalle: jornadas historicas con mas huevos rotos que totales
SELECT
    l.farm_id,
    dr.lot_id,
    l.code AS lot_code,
    dr.id AS daily_record_id,
    dr.record_date,
    dr.eggs_total,
    dr.cracked_eggs
FROM daily_record dr
JOIN lot l ON l.id = dr.lot_id
WHERE dr.cracked_eggs > dr.eggs_total
ORDER BY dr.record_date DESC, dr.id;

-- 3. Detalle: renglones de venta con clasificacion fuera de catalogo
SELECT
    s.farm_id,
    s.id AS sale_id,
    s.sale_date,
    si.id AS sale_item_id,
    si.grade,
    si.units
FROM sale_item si
JOIN sale s ON s.id = si.sale_id
WHERE si.grade NOT IN ('C', 'B', 'A', 'AA', 'AAA', 'JUMBO', 'UNCLASSIFIED')
ORDER BY s.sale_date DESC, s.id;

-- 4. Detalle: renglones de venta confirmados sin asignacion completa por lote (LEGACY_UNALLOCATED)
SELECT
    s.farm_id,
    s.id AS sale_id,
    s.sale_date,
    s.customer_name,
    si.id AS sale_item_id,
    si.grade,
    si.units AS expected_units,
    COALESCE(SUM(sa.quantity), 0) AS allocated_units
FROM sale_item si
JOIN sale s ON s.id = si.sale_id
LEFT JOIN sale_allocation sa ON sa.sale_item_id = si.id
WHERE s.status = 'CONFIRMED'
GROUP BY s.farm_id, s.id, s.sale_date, s.customer_name, si.id, si.grade, si.units
HAVING COALESCE(SUM(sa.quantity), 0) <> si.units
ORDER BY s.sale_date DESC, s.id, si.id;
