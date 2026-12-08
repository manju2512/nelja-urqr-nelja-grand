-- ==============================================================================
-- V6 (PostgreSQL Production): Financial FK ON DELETE RESTRICT & Partial Unique Indexes
-- Automatically executed by Flyway in SPRING_PROFILES_ACTIVE=prod without affecting H2 dev
-- ==============================================================================

-- 1. Dynamically replace existing order_id FKs on payments & order_items with ON DELETE RESTRICT
DO $$
DECLARE
    con_name text;
BEGIN
    FOR con_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
        WHERE c.contype = 'f' AND t.relname = 'payments' AND a.attname = 'order_id'
    LOOP
        EXECUTE format('ALTER TABLE payments DROP CONSTRAINT %I', con_name);
    END LOOP;
    ALTER TABLE payments ADD CONSTRAINT payments_order_id_fkey
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE RESTRICT;

    FOR con_name IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_attribute a ON a.attrelid = t.oid AND a.attnum = ANY(c.conkey)
        WHERE c.contype = 'f' AND t.relname = 'order_items' AND a.attname = 'order_id'
    LOOP
        EXECUTE format('ALTER TABLE order_items DROP CONSTRAINT %I', con_name);
    END LOOP;
    ALTER TABLE order_items ADD CONSTRAINT order_items_order_id_fkey
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE RESTRICT;
END $$;

-- 2. Pre-flight dedupe of any legacy duplicate ACTIVE dining_sessions or shift_records
UPDATE dining_sessions ds
SET status = 'CLOSED', closed_at = COALESCE(ds.closed_at, NOW())
WHERE ds.status = 'ACTIVE'
  AND ds.id NOT IN (
      SELECT DISTINCT ON (table_number, seat_number) id
      FROM dining_sessions
      WHERE status = 'ACTIVE'
      ORDER BY table_number, seat_number, created_at DESC, id DESC
  );

-- Re-point any seat whose active_session_id referenced a just-closed duplicate session
UPDATE table_seats ts
SET active_session_id = keeper.id,
    device_token = COALESCE(keeper.device_token, ts.device_token)
FROM (
    SELECT DISTINCT ON (table_number, seat_number) id, table_number, seat_number, device_token
    FROM dining_sessions
    WHERE status = 'ACTIVE'
    ORDER BY table_number, seat_number, created_at DESC, id DESC
) keeper
WHERE ts.table_number = keeper.table_number
  AND ts.seat_number = keeper.seat_number
  AND ts.active_session_id IS NOT NULL
  AND ts.active_session_id <> keeper.id;

-- Clear dangling seat session bindings pointing to already-CLOSED sessions when no ACTIVE session remains
UPDATE table_seats ts
SET active_session_id = NULL
WHERE ts.active_session_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM dining_sessions ds
      WHERE ds.id = ts.active_session_id AND ds.status = 'ACTIVE'
  );

UPDATE shift_records sr
SET status = 'CLOSED', closed_at = COALESCE(sr.closed_at, NOW())
WHERE sr.status = 'ACTIVE'
  AND sr.id NOT IN (
      SELECT id FROM shift_records WHERE status = 'ACTIVE' ORDER BY started_at DESC, id DESC LIMIT 1
  );

-- 3. Partial unique indexes preventing duplicate ACTIVE dining sessions per seat or multiple ACTIVE shifts
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_session_per_seat
    ON dining_sessions(table_number, seat_number) WHERE status = 'ACTIVE';

CREATE UNIQUE INDEX IF NOT EXISTS uq_single_active_shift
    ON shift_records(status) WHERE status = 'ACTIVE';
