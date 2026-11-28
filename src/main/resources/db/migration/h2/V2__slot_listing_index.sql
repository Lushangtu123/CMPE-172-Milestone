-- The public session list filters on active slots and orders by start time.
CREATE INDEX idx_slots_active_start ON availability_slots (active, start_time);
