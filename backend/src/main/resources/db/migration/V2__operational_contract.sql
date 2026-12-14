ALTER TABLE farm
    ADD COLUMN currency char(3) NOT NULL DEFAULT 'COP'
        CHECK (currency ~ '^[A-Z]{3}$'),
    ADD COLUMN units_per_carton integer NOT NULL DEFAULT 30
        CHECK (units_per_carton BETWEEN 1 AND 1000);

ALTER TABLE lot
    ADD CONSTRAINT uq_lot_farm_id UNIQUE (farm_id, id),
    ADD COLUMN closed_at timestamptz,
    ADD COLUMN closed_by uuid REFERENCES app_user(id),
    ADD COLUMN close_reason varchar(255);

ALTER TABLE daily_record
    ADD CONSTRAINT ck_daily_cracked_within_total CHECK (cracked_eggs <= eggs_total) NOT VALID;

ALTER TABLE population_event
    DROP CONSTRAINT population_event_event_type_check,
    ADD CONSTRAINT ck_population_event_type
        CHECK (event_type IN ('MORTALITY', 'ADDITION', 'TRANSFER_IN', 'TRANSFER_OUT')),
    ADD COLUMN created_by uuid REFERENCES app_user(id),
    ADD COLUMN daily_record_id uuid,
    ADD COLUMN transfer_id uuid,
    ADD CONSTRAINT uq_population_day UNIQUE (daily_record_id),
    ADD CONSTRAINT ck_population_day_mortality
        CHECK (daily_record_id IS NULL OR event_type = 'MORTALITY'),
    ADD CONSTRAINT ck_population_transfer_type
        CHECK (transfer_id IS NULL OR event_type IN ('TRANSFER_IN', 'TRANSFER_OUT'));

ALTER TABLE daily_record
    ADD CONSTRAINT uq_daily_lot_id UNIQUE (lot_id, id);

ALTER TABLE population_event
    ADD CONSTRAINT fk_population_day_lot
        FOREIGN KEY (lot_id, daily_record_id) REFERENCES daily_record(lot_id, id);

CREATE UNIQUE INDEX ux_population_transfer_leg
    ON population_event(transfer_id, event_type) WHERE transfer_id IS NOT NULL;

ALTER TABLE sale
    ADD CONSTRAINT uq_sale_farm_id UNIQUE (farm_id, id),
    ADD COLUMN status varchar(12) NOT NULL DEFAULT 'CONFIRMED'
        CHECK (status IN ('CONFIRMED', 'VOIDED')),
    ADD COLUMN voided_at timestamptz,
    ADD COLUMN voided_by uuid REFERENCES app_user(id),
    ADD COLUMN void_reason varchar(255),
    ADD CONSTRAINT ck_sale_void_metadata CHECK (
        (status = 'CONFIRMED' AND voided_at IS NULL AND voided_by IS NULL AND void_reason IS NULL)
        OR (status = 'VOIDED' AND voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL)
    );

ALTER TABLE sale_item
    DROP CONSTRAINT sale_item_cartons_check,
    ADD CONSTRAINT uq_sale_item_sale_id UNIQUE (sale_id, id),
    ADD COLUMN units_per_carton integer CHECK (units_per_carton BETWEEN 1 AND 1000),
    ADD CONSTRAINT ck_sale_item_cartons CHECK (
        cartons >= 0 AND (units_per_carton IS NULL OR cartons::bigint * units_per_carton <= units)
    ),
    ADD CONSTRAINT ck_sale_item_grade CHECK (grade IN ('C','B','A','AA','AAA','JUMBO','UNCLASSIFIED')) NOT VALID;

CREATE TABLE sale_allocation (
    sale_item_id uuid NOT NULL,
    sale_id uuid NOT NULL,
    farm_id uuid NOT NULL,
    lot_id uuid NOT NULL,
    quantity integer NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (sale_item_id, lot_id),
    FOREIGN KEY (sale_id, sale_item_id) REFERENCES sale_item(sale_id, id),
    FOREIGN KEY (farm_id, sale_id) REFERENCES sale(farm_id, id),
    FOREIGN KEY (farm_id, lot_id) REFERENCES lot(farm_id, id)
);
CREATE INDEX idx_sale_allocation_lot ON sale_allocation(farm_id, lot_id);

ALTER TABLE expense
    ADD COLUMN lot_id uuid,
    ADD CONSTRAINT fk_expense_farm_lot FOREIGN KEY (farm_id, lot_id) REFERENCES lot(farm_id, id),
    ADD COLUMN voided_at timestamptz,
    ADD COLUMN voided_by uuid REFERENCES app_user(id),
    ADD COLUMN void_reason varchar(255),
    ADD CONSTRAINT ck_expense_void_metadata CHECK (
        (voided_at IS NULL AND voided_by IS NULL AND void_reason IS NULL)
        OR (voided_at IS NOT NULL AND voided_by IS NOT NULL AND void_reason IS NOT NULL)
    );

ALTER TABLE audit_event
    ADD COLUMN actor_user_id uuid REFERENCES app_user(id),
    ADD COLUMN trace_id varchar(64);
CREATE INDEX idx_audit_farm_time ON audit_event(farm_id, created_at DESC, id DESC);

CREATE TABLE api_idempotency (
    farm_id uuid NOT NULL,
    user_id uuid NOT NULL,
    operation varchar(80) NOT NULL,
    request_key uuid NOT NULL,
    request_hash char(64) NOT NULL CHECK (request_hash ~ '^[0-9a-f]{64}$'),
    response_status smallint NOT NULL CHECK (response_status BETWEEN 200 AND 299),
    response_body jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (farm_id, user_id, operation, request_key),
    FOREIGN KEY (farm_id, user_id) REFERENCES farm_user(farm_id, user_id)
);

CREATE TABLE assistant_thread (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    farm_id uuid NOT NULL,
    created_by uuid NOT NULL,
    title varchar(160) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (farm_id, id),
    FOREIGN KEY (farm_id, created_by) REFERENCES farm_user(farm_id, user_id)
);
CREATE INDEX idx_assistant_thread_creator ON assistant_thread(farm_id, created_by, created_at DESC);

CREATE TABLE assistant_message (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    farm_id uuid NOT NULL,
    thread_id uuid NOT NULL,
    role varchar(12) NOT NULL CHECK (role IN ('USER', 'ASSISTANT')),
    content text NOT NULL CHECK (char_length(content) BETWEEN 1 AND 12000),
    sources jsonb NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(sources) = 'array'),
    trace_id varchar(64),
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (farm_id, thread_id) REFERENCES assistant_thread(farm_id, id)
);
CREATE INDEX idx_assistant_message_thread ON assistant_message(thread_id, created_at, id);
