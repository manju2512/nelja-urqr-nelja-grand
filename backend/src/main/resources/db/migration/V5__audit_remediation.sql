-- ==============================================================================
-- V5: WHITE-BOX AUDIT REMEDIATION — OPTIMISTIC LOCKING, SHIFT SCOPING & OUTBOX
-- Compatible with PostgreSQL 16 (prod) and H2 MODE=PostgreSQL (dev)
-- ==============================================================================

-- 1. Add optimistic locking (@Version) to remaining mutable operational entities
ALTER TABLE menu_items ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE promo_offers ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE settlement_sessions ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE table_seats ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE service_pings ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE waiting_queue_tokens ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE hardware_devices ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- 2. Scope petty expenses to shift_id so Cash Till summary never subtracts prior shifts
ALTER TABLE petty_expenses ADD COLUMN shift_id VARCHAR(64);
CREATE INDEX idx_petty_expenses_shift ON petty_expenses(shift_id, created_at DESC);

-- 3. Composite index for poison-pill-free outbox polling (published=false AND retry_count < 10)
CREATE INDEX idx_outbox_poll_active ON outbox_events(published, retry_count, created_at);

-- 4. Allow 100% comp / 0.00 manual settlements cleanly (keep non-negative)
-- Note: V1 check constraint on payments.amount stays compatible; 100% comps mark OrderStatus.COMP
