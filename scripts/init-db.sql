-- Initial database schema for payment workflows
-- Phase 1: Simple CRUD (will migrate to event sourcing in Phase 2)

-- Create database (if not exists via environment variables)
-- The database is already created by POSTGRES_DB environment variable

-- Phase 1: Simple payment state table (CRUD approach)
CREATE TABLE IF NOT EXISTS payments (
    id UUID PRIMARY KEY,
    state VARCHAR(50) NOT NULL,  -- 'Pending', 'Authorized', 'Captured', 'Failed'
    amount DECIMAL(19, 4) NOT NULL,

    -- State-specific fields (nullable based on state)
    auth_code VARCHAR(255),
    transaction_id VARCHAR(255),
    failure_reason VARCHAR(100),

    -- Timestamps
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    authorized_at TIMESTAMP,
    captured_at TIMESTAMP,
    failed_at TIMESTAMP,

    -- Metadata
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    version INT NOT NULL DEFAULT 1
);

-- Index for querying by state
CREATE INDEX IF NOT EXISTS idx_payments_state ON payments(state);

-- Index for time-based queries
CREATE INDEX IF NOT EXISTS idx_payments_created_at ON payments(created_at);

-- Function to update updated_at timestamp
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = CURRENT_TIMESTAMP;
    RETURN NEW;
END;
$$ language 'plpgsql';

-- Trigger to auto-update updated_at
CREATE TRIGGER update_payments_updated_at BEFORE UPDATE ON payments
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

-- Insert some test data for verification
INSERT INTO payments (id, state, amount, created_at)
VALUES
    ('00000000-0000-0000-0000-000000000001', 'Pending', 100.00, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000002', 'Pending', 250.50, CURRENT_TIMESTAMP)
ON CONFLICT (id) DO NOTHING;

-- Grant permissions
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO payment_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO payment_user;
