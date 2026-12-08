-- ==============================================================================
-- THOOGUDEEPA DONNE BIRYANI MANE — NORMALIZED PRODUCTION SCHEMA (V1)
-- Compatible with PostgreSQL 16 (prod) and H2 MODE=PostgreSQL (local dev)
-- ==============================================================================

-- 1. Dining Tables (34 Physical Table Pods)
CREATE TABLE dining_tables (
    id VARCHAR(32) PRIMARY KEY,
    table_number VARCHAR(16) NOT NULL UNIQUE,
    section VARCHAR(64) NOT NULL,
    capacity INTEGER NOT NULL CHECK (capacity > 0),
    status VARCHAR(24) NOT NULL DEFAULT 'VACANT',
    guest_count INTEGER NOT NULL DEFAULT 0 CHECK (guest_count >= 0),
    current_bill DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    server_name VARCHAR(64) NOT NULL DEFAULT 'Floor Captain',
    kot_count INTEGER NOT NULL DEFAULT 0 CHECK (kot_count >= 0),
    merge_group_id VARCHAR(64),
    is_merge_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    removed_chairs_json TEXT NOT NULL DEFAULT '[]',
    seated_time TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 2. Table Seats (133 Single-Occupancy Seats)
CREATE TABLE table_seats (
    id VARCHAR(32) PRIMARY KEY,
    table_number VARCHAR(16) NOT NULL REFERENCES dining_tables(table_number) ON DELETE CASCADE,
    seat_number INTEGER NOT NULL CHECK (seat_number > 0),
    status VARCHAR(24) NOT NULL DEFAULT 'VACANT',
    active_order_id VARCHAR(64),
    device_token VARCHAR(128),
    merged_group_key VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_table_seat UNIQUE (table_number, seat_number)
);

-- 3. Unified Menu Catalog & 86 Stock Control (Replaces static TS + mismatched menu_86)
CREATE TABLE menu_items (
    id VARCHAR(32) PRIMARY KEY,
    name VARCHAR(128) NOT NULL,
    price DECIMAL(10, 2) NOT NULL CHECK (price >= 0),
    category VARCHAR(64) NOT NULL,
    dietary_type VARCHAR(16) NOT NULL DEFAULT 'NON_VEG',
    badge VARCHAR(64),
    description TEXT,
    image_url VARCHAR(255),
    prep_mode VARCHAR(64) NOT NULL DEFAULT 'Dum Pot',
    options_group1_json TEXT,
    options_group2_json TEXT,
    is_86 BOOLEAN NOT NULL DEFAULT FALSE,
    prep_delay_minutes INTEGER NOT NULL DEFAULT 0 CHECK (prep_delay_minutes >= 0),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 4. Orders (Seat-Isolated Orders with Idempotency & Canonical Totals)
CREATE TABLE orders (
    id VARCHAR(64) PRIMARY KEY,
    idempotency_key VARCHAR(128) UNIQUE,
    table_number VARCHAR(16) NOT NULL REFERENCES dining_tables(table_number) ON DELETE CASCADE,
    seat_number INTEGER NOT NULL DEFAULT 1 CHECK (seat_number > 0),
    guest_name VARCHAR(128) NOT NULL DEFAULT 'Guest',
    guest_count INTEGER NOT NULL DEFAULT 1 CHECK (guest_count > 0),
    subtotal DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    promo_code VARCHAR(32),
    cgst_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    sgst_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    tax_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    tip_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    total_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    status VARCHAR(24) NOT NULL DEFAULT 'UNPAID',
    void_reason VARCHAR(255),
    source VARCHAR(32) NOT NULL DEFAULT 'CUSTOMER',
    device_token VARCHAR(128),
    payment_method VARCHAR(24),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 5. KDS Tickets (Kitchen Master Pass Queue)
CREATE TABLE kds_tickets (
    id VARCHAR(64) PRIMARY KEY,
    order_id VARCHAR(64) NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    table_number VARCHAR(16) NOT NULL REFERENCES dining_tables(table_number) ON DELETE CASCADE,
    seat_number INTEGER NOT NULL DEFAULT 1,
    server_name VARCHAR(64) NOT NULL DEFAULT 'System',
    status VARCHAR(24) NOT NULL DEFAULT 'NEW',
    source VARCHAR(32) NOT NULL DEFAULT 'CUSTOMER',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 6. Order Items (Canonical Line Items Linked to Both Order & KDS Ticket)
CREATE TABLE order_items (
    id VARCHAR(64) PRIMARY KEY,
    order_id VARCHAR(64) NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    ticket_id VARCHAR(64) NOT NULL REFERENCES kds_tickets(id) ON DELETE CASCADE,
    menu_item_id VARCHAR(32),
    table_number VARCHAR(16) NOT NULL,
    seat_number INTEGER NOT NULL DEFAULT 1,
    original_seat_number INTEGER NOT NULL DEFAULT 1,
    name VARCHAR(128) NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 1 CHECK (quantity > 0 AND quantity <= 50),
    unit_price DECIMAL(10, 2) NOT NULL CHECK (unit_price >= 0),
    add_ons_total DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    line_total DECIMAL(12, 2) NOT NULL CHECK (line_total >= 0),
    stage VARCHAR(24) NOT NULL DEFAULT 'PLACED',
    prep_mode VARCHAR(64) NOT NULL DEFAULT 'Dum Pot',
    selected_option VARCHAR(128),
    add_ons_json TEXT NOT NULL DEFAULT '[]',
    notes VARCHAR(500),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 7. Payment Ledger (Razorpay + Direct UPI + Cash + Card)
CREATE TABLE payments (
    id VARCHAR(64) PRIMARY KEY,
    order_id VARCHAR(64) NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    table_number VARCHAR(16) NOT NULL,
    seat_number INTEGER NOT NULL DEFAULT 1,
    amount DECIMAL(12, 2) NOT NULL CHECK (amount > 0),
    tip_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    discount_amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    cash_tendered DECIMAL(12, 2),
    change_given DECIMAL(12, 2),
    payment_method VARCHAR(24) NOT NULL DEFAULT 'UPI',
    gateway_ref VARCHAR(128),
    razorpay_order_id VARCHAR(128),
    razorpay_payment_id VARCHAR(128),
    bank_utr VARCHAR(128) UNIQUE,
    collected_by VARCHAR(64),
    collected_at_counter BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    confirmed_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 8. First-Class Settlement Sessions (No longer stuffed in pings!)
CREATE TABLE settlement_sessions (
    session_key VARCHAR(64) PRIMARY KEY,
    table_number VARCHAR(16) NOT NULL,
    seat_number INTEGER,
    payment_method VARCHAR(24) NOT NULL DEFAULT 'UPI',
    amount DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    upi_verified BOOLEAN NOT NULL DEFAULT FALSE,
    settled BOOLEAN NOT NULL DEFAULT FALSE,
    invoice_number VARCHAR(64),
    bank_utr VARCHAR(128),
    snapshot_json TEXT,
    initiated_by VARCHAR(64),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 9. Service Pings (Clean Service Alerts)
CREATE TABLE service_pings (
    id VARCHAR(64) PRIMARY KEY,
    table_number VARCHAR(16) NOT NULL,
    seat_number INTEGER NOT NULL DEFAULT 1,
    type VARCHAR(32) NOT NULL,
    guest_name VARCHAR(128) NOT NULL DEFAULT 'Guest',
    message VARCHAR(500),
    status VARCHAR(24) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at TIMESTAMP WITH TIME ZONE
);

-- 10. Unified Staff Roster & Auth (Waiter Mobile, Tablet, Kitchen, Manager)
CREATE TABLE staff_members (
    id VARCHAR(32) PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    role VARCHAR(24) NOT NULL,
    pin_code VARCHAR(128) NOT NULL,
    assigned_section VARCHAR(64) NOT NULL DEFAULT 'ALL',
    status VARCHAR(24) NOT NULL DEFAULT 'ON_DUTY',
    cash_collected DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    cash_handed_over DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    tips_earned DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    tips_paid DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    shift_started_at TIMESTAMP WITH TIME ZONE,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 11. Manager M6: Waiting Queue Tokens
CREATE TABLE waiting_queue_tokens (
    id VARCHAR(64) PRIMARY KEY,
    token_number VARCHAR(16) NOT NULL,
    guest_name VARCHAR(128) NOT NULL,
    phone VARCHAR(24),
    party_size INTEGER NOT NULL CHECK (party_size > 0),
    preferred_section VARCHAR(64) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'WAITING',
    assigned_table VARCHAR(16),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    seated_at TIMESTAMP WITH TIME ZONE
);

-- 12. Manager M10/M12: Promo Offers & Rules
CREATE TABLE promo_offers (
    id VARCHAR(64) PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    title VARCHAR(128) NOT NULL,
    discount_type VARCHAR(16) NOT NULL DEFAULT 'PERCENT',
    discount_value DECIMAL(10, 2) NOT NULL CHECK (discount_value > 0),
    min_order_amount DECIMAL(10, 2) NOT NULL DEFAULT 0.00,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    usage_count INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 13. Manager M13: Petty Cash Expenses
CREATE TABLE petty_expenses (
    id VARCHAR(64) PRIMARY KEY,
    category VARCHAR(64) NOT NULL,
    description VARCHAR(255) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL CHECK (amount > 0),
    recorded_by VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 14. Manager M1/M13: Shift & Cash Till Records
CREATE TABLE shift_records (
    id VARCHAR(32) PRIMARY KEY,
    shift_name VARCHAR(64) NOT NULL,
    manager_name VARCHAR(64) NOT NULL,
    opening_float DECIMAL(12, 2) NOT NULL DEFAULT 50000.00,
    counter_cash_sales DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    waiter_cash_handovers DECIMAL(12, 2) NOT NULL DEFAULT 0.00,
    counter_locked BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(24) NOT NULL DEFAULT 'ACTIVE',
    started_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_at TIMESTAMP WITH TIME ZONE
);

-- 15. Manager M15: Printer & Hardware Health
CREATE TABLE hardware_devices (
    id VARCHAR(32) PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    device_type VARCHAR(32) NOT NULL,
    location VARCHAR(64) NOT NULL,
    ip_address VARCHAR(45),
    status VARCHAR(24) NOT NULL DEFAULT 'ONLINE',
    paper_level_pct INTEGER NOT NULL DEFAULT 100,
    last_ping_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- Indexes
CREATE INDEX idx_tables_status ON dining_tables(status);
CREATE INDEX idx_seats_table ON table_seats(table_number);
CREATE INDEX idx_seats_device ON table_seats(device_token);
CREATE INDEX idx_orders_table_seat ON orders(table_number, seat_number);
CREATE INDEX idx_orders_status ON orders(status);
CREATE INDEX idx_order_items_order ON order_items(order_id);
CREATE INDEX idx_order_items_ticket ON order_items(ticket_id);
CREATE INDEX idx_order_items_stage ON order_items(stage);
CREATE INDEX idx_kds_tickets_table ON kds_tickets(table_number);
CREATE INDEX idx_kds_tickets_status ON kds_tickets(status);
CREATE INDEX idx_payments_order ON payments(order_id);
CREATE INDEX idx_payments_rzp_order ON payments(razorpay_order_id);
CREATE INDEX idx_pings_table_status ON service_pings(table_number, status);
CREATE INDEX idx_queue_status ON waiting_queue_tokens(status);
