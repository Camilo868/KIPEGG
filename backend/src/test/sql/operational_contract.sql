BEGIN;

DO $$
DECLARE
    farm_a uuid;
    farm_b uuid;
    lot_a uuid;
    lot_b uuid;
    daily_id uuid;
    second_daily_id uuid;
    sale_id uuid;
    item_id uuid;
BEGIN
    INSERT INTO farm (name) VALUES ('Prueba A') RETURNING id INTO farm_a;
    INSERT INTO farm (name) VALUES ('Prueba B') RETURNING id INTO farm_b;
    INSERT INTO lot (farm_id, code, entry_date, initial_birds, current_birds)
        VALUES (farm_a, 'A-1', DATE '2026-12-14', 500, 500) RETURNING id INTO lot_a;
    INSERT INTO lot (farm_id, code, entry_date, initial_birds, current_birds)
        VALUES (farm_b, 'B-1', DATE '2026-12-14', 200, 200) RETURNING id INTO lot_b;
    INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs, mortality)
        VALUES (lot_a, DATE '2026-12-14', 42.50, 410, 7, 1) RETURNING id INTO daily_id;
    INSERT INTO population_event (lot_id, event_date, event_type, quantity, daily_record_id)
        VALUES (lot_a, DATE '2026-12-14', 'MORTALITY', 1, daily_id);
    INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs)
        VALUES (lot_a, DATE '2026-12-16', 40, 400, 5) RETURNING id INTO second_daily_id;
    INSERT INTO population_event (lot_id, event_date, event_type, quantity, transfer_id)
        VALUES (lot_a, DATE '2026-12-14', 'TRANSFER_IN', 10, gen_random_uuid());
    INSERT INTO sale (farm_id, sale_date, customer_name, total_amount)
        VALUES (farm_a, DATE '2026-12-14', 'Consumidor final', 24000) RETURNING id INTO sale_id;
    INSERT INTO sale_item (sale_id, grade, cartons, units, unit_price, units_per_carton)
        VALUES (sale_id, 'A', 0, 30, 800, 30) RETURNING id INTO item_id;
    INSERT INTO sale_allocation (sale_item_id, sale_id, farm_id, lot_id, quantity)
        VALUES (item_id, sale_id, farm_a, lot_a, 30);
    INSERT INTO expense (farm_id, lot_id, expense_date, category, amount, description)
        VALUES (farm_a, lot_a, DATE '2026-12-14', 'FEED', 20000, 'Alimento');

    BEGIN
        INSERT INTO population_event (lot_id, event_date, event_type, quantity, daily_record_id)
            VALUES (lot_a, DATE '2026-12-14', 'MORTALITY', 1, daily_id);
        RAISE EXCEPTION 'Se aceptó una segunda baja para la jornada';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    BEGIN
        INSERT INTO population_event (lot_id, event_date, event_type, quantity, daily_record_id)
            VALUES (lot_b, DATE '2026-12-16', 'MORTALITY', 1, second_daily_id);
        RAISE EXCEPTION 'Se aceptó una baja de otro lote';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        INSERT INTO daily_record (lot_id, record_date, feed_kg, eggs_total, cracked_eggs)
            VALUES (lot_a, DATE '2026-12-15', 10, 2, 3);
        RAISE EXCEPTION 'Se aceptaron más huevos rotos que huevos totales';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        INSERT INTO sale_allocation (sale_item_id, sale_id, farm_id, lot_id, quantity)
            VALUES (item_id, sale_id, farm_a, lot_b, 5);
        RAISE EXCEPTION 'Se aceptó stock de otra granja';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        INSERT INTO expense (farm_id, lot_id, expense_date, category, amount, description)
            VALUES (farm_a, lot_b, DATE '2026-12-14', 'FEED', 20000, 'Alimento');
        RAISE EXCEPTION 'Se aceptó un gasto asociado a un lote de otra granja';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
END;
$$;

ROLLBACK;
