-- ==============================================================================
-- V4: PRODUCTION CONCURRENCY, SECURITY & FINANCIAL INTEGRITY HARDENING
-- Compatible with PostgreSQL 16 (prod) and H2 MODE=PostgreSQL (dev)
-- ==============================================================================

-- 1. Multi-batch session payment link & Razorpay replay prevention
ALTER TABLE payments ADD COLUMN session_id VARCHAR(64);
CREATE UNIQUE INDEX uq_payments_razorpay_pid ON payments(razorpay_payment_id);

-- 2. Prevent duplicate double-entry journal entries for the same payment/reference
CREATE UNIQUE INDEX uq_journal_reference ON journal_entries(reference_type, reference_id);

-- 3. Outbox retry tracking
ALTER TABLE outbox_events ADD COLUMN retry_count INTEGER NOT NULL DEFAULT 0;

-- 4. Optimistic locking (@Version) on financial & KDS tables
ALTER TABLE shift_records ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE staff_members ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE kds_tickets ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE order_items ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- 5. Hot-path composite indexes for 34-table / 133-seat peak concurrency
CREATE INDEX idx_kds_tickets_order ON kds_tickets(order_id);
CREATE INDEX idx_orders_table_status ON orders(table_number, status);
CREATE INDEX idx_orders_session_status ON orders(session_id, status);
CREATE INDEX idx_orders_status_created ON orders(status, created_at DESC);
CREATE INDEX idx_payments_gateway_ref ON payments(gateway_ref);
CREATE INDEX idx_payments_status_confirmed ON payments(status, confirmed_at DESC);
CREATE INDEX idx_payments_session ON payments(session_id);
CREATE INDEX idx_settlement_table ON settlement_sessions(table_number);
CREATE INDEX idx_tables_merge_group ON dining_tables(merge_group_id);
CREATE INDEX idx_seats_table_status ON table_seats(table_number, status);
