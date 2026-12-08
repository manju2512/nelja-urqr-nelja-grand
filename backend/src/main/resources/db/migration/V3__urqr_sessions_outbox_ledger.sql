-- ==============================================================================
-- V3: URQR ARCHITECTURE UPGRADE
-- 1. First-class Dining Sessions (unique sessionId per QR scan, 1-device-per-seat lock)
-- 2. Session & Batch isolation on Orders, KDS Tickets, and Order Items
-- 3. Transactional Outbox (outbox_events) for Centrifugo / SSE reliable push
-- 4. Double-Entry Accounting Ledger (journal_entries + journal_lines)
-- 5. Optimistic Concurrency (@Version) columns
-- ==============================================================================

CREATE TABLE dining_sessions (
    id VARCHAR(64) PRIMARY KEY,
    table_number VARCHAR(16) NOT NULL REFERENCES dining_tables(table_number) ON DELETE CASCADE,
    seat_number INTEGER NOT NULL CHECK (seat_number > 0),
    device_token VARCHAR(128) NOT NULL,
    guest_name VARCHAR(128) NOT NULL DEFAULT 'Guest',
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    batch_counter INTEGER NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_dining_sessions_table_seat_status ON dining_sessions(table_number, seat_number, status);
CREATE INDEX idx_dining_sessions_device_status ON dining_sessions(device_token, status);

ALTER TABLE table_seats ADD COLUMN active_session_id VARCHAR(64);
ALTER TABLE orders ADD COLUMN session_id VARCHAR(64);
ALTER TABLE orders ADD COLUMN batch_number INTEGER NOT NULL DEFAULT 1;
ALTER TABLE orders ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE kds_tickets ADD COLUMN session_id VARCHAR(64);
ALTER TABLE kds_tickets ADD COLUMN batch_number INTEGER NOT NULL DEFAULT 1;
ALTER TABLE order_items ADD COLUMN session_id VARCHAR(64);
ALTER TABLE order_items ADD COLUMN batch_number INTEGER NOT NULL DEFAULT 1;
ALTER TABLE dining_tables ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE payments ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

CREATE INDEX idx_orders_session ON orders(session_id);
CREATE INDEX idx_kds_tickets_session ON kds_tickets(session_id);
CREATE INDEX idx_order_items_session ON order_items(session_id);

-- Transactional Outbox for reliable Centrifugo + SSE event delivery
CREATE TABLE outbox_events (
    id VARCHAR(64) PRIMARY KEY,
    event_type VARCHAR(64) NOT NULL,
    channel VARCHAR(128) NOT NULL,
    table_number VARCHAR(16),
    seat_number INTEGER,
    session_id VARCHAR(64),
    payload_json TEXT NOT NULL,
    published BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    published_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_outbox_published ON outbox_events(published, created_at);

-- Immutable Double-Entry Financial Ledger (URQR Financial Standard)
CREATE TABLE journal_entries (
    id VARCHAR(64) PRIMARY KEY,
    reference_type VARCHAR(32) NOT NULL,
    reference_id VARCHAR(64) NOT NULL,
    session_id VARCHAR(64),
    table_number VARCHAR(16),
    description VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE journal_lines (
    id VARCHAR(64) PRIMARY KEY,
    entry_id VARCHAR(64) NOT NULL REFERENCES journal_entries(id) ON DELETE CASCADE,
    account_code VARCHAR(32) NOT NULL,
    account_name VARCHAR(64) NOT NULL,
    debit_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00 CHECK (debit_amount >= 0),
    credit_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00 CHECK (credit_amount >= 0)
);

CREATE INDEX idx_journal_ref ON journal_entries(reference_type, reference_id);
CREATE INDEX idx_journal_lines_entry ON journal_lines(entry_id);
