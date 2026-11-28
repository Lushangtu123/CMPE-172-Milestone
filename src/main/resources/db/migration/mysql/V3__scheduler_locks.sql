-- ShedLock: one row per scheduled job, so only one app instance runs a job at a time.
CREATE TABLE IF NOT EXISTS shedlock (
 name VARCHAR(64) NOT NULL,
 lock_until TIMESTAMP(3) NOT NULL,
 locked_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 locked_by VARCHAR(255) NOT NULL,
 PRIMARY KEY (name)
);
