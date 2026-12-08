-- Run once on PostgreSQL 16 production DB after Flyway V1-V5 completes:
-- 1. Enforce ON DELETE RESTRICT on financial tables (payments, order_items, orders)
ALTER TABLE payments DROP CONSTRAINT IF EXISTS payments_order_id_fkey;
ALTER TABLE payments ADD CONSTRAINT payments_order_id_fkey
    FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE RESTRICT;

ALTER TABLE order_items DROP CONSTRAINT IF EXISTS order_items_order_id_fkey;
ALTER TABLE order_items ADD CONSTRAINT order_items_order_id_fkey
    FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE RESTRICT;

-- 2. Partial unique indexes preventing duplicate ACTIVE dining sessions or ACTIVE shifts
CREATE UNIQUE INDEX IF NOT EXISTS uq_active_session_per_seat
    ON dining_sessions(table_number, seat_number) WHERE status = 'ACTIVE';
CREATE UNIQUE INDEX IF NOT EXISTS uq_single_active_shift
    ON shift_records(status) WHERE status = 'ACTIVE';
