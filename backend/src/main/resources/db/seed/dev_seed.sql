-- Datos semilla para desarrollo y staging (NO ubicar en db/migration para evitar carga en produccion).
-- Idempotente: puede re-ejecutarse de forma segura.
-- Credenciales de prueba locales/staging (contrasena comun): KipEggDev123!
--   Granja A (Granja La Esperanza): owner_a (OWNER), admin_a (ADMIN), operator_a (OPERATOR)
--   Granja B (Granja El Mirador):   owner_b (OWNER)

BEGIN;

INSERT INTO farm (id, name, timezone, currency, units_per_carton)
VALUES
    ('11111111-1111-4111-8111-111111111111', 'Granja La Esperanza', 'America/Bogota', 'COP', 30),
    ('22222222-2222-4222-8222-222222222222', 'Granja El Mirador', 'America/Bogota', 'COP', 30)
ON CONFLICT (id) DO NOTHING;

INSERT INTO app_user (id, username, password_hash)
VALUES
    ('aaaa1111-1111-4111-8111-111111111111', 'owner_a', crypt('KipEggDev123!', gen_salt('bf', 10))),
    ('aaaa2222-2222-4222-8222-222222222222', 'admin_a', crypt('KipEggDev123!', gen_salt('bf', 10))),
    ('aaaa3333-3333-4333-8333-333333333333', 'operator_a', crypt('KipEggDev123!', gen_salt('bf', 10))),
    ('bbbb1111-1111-4111-8111-111111111111', 'owner_b', crypt('KipEggDev123!', gen_salt('bf', 10)))
ON CONFLICT DO NOTHING;

INSERT INTO farm_user (farm_id, user_id, role, active)
VALUES
    ('11111111-1111-4111-8111-111111111111', 'aaaa1111-1111-4111-8111-111111111111', 'OWNER', true),
    ('11111111-1111-4111-8111-111111111111', 'aaaa2222-2222-4222-8222-222222222222', 'ADMIN', true),
    ('11111111-1111-4111-8111-111111111111', 'aaaa3333-3333-4333-8333-333333333333', 'OPERATOR', true),
    ('22222222-2222-4222-8222-222222222222', 'bbbb1111-1111-4111-8111-111111111111', 'OWNER', true)
ON CONFLICT (farm_id, user_id) DO NOTHING;

INSERT INTO lot (id, farm_id, code, entry_date, initial_birds, current_birds, status, closed_at, closed_by, close_reason)
VALUES
    (
        '33333333-3333-4333-8333-333333333301',
        '11111111-1111-4111-8111-111111111111',
        'LOT-A1',
        DATE '2026-12-01',
        500,
        500,
        'ACTIVE',
        NULL,
        NULL,
        NULL
    ),
    (
        '33333333-3333-4333-8333-333333333300',
        '11111111-1111-4111-8111-111111111111',
        'LOT-A0',
        DATE '2026-01-15',
        250,
        0,
        'CLOSED',
        TIMESTAMPTZ '2026-11-30T23:59:59Z',
        'aaaa1111-1111-4111-8111-111111111111',
        'Fin de ciclo productivo de prueba'
    ),
    (
        '44444444-4444-4444-8444-444444444401',
        '22222222-2222-4222-8222-222222222222',
        'LOT-B1',
        DATE '2026-12-01',
        200,
        200,
        'ACTIVE',
        NULL,
        NULL,
        NULL
    )
ON CONFLICT DO NOTHING;

COMMIT;
