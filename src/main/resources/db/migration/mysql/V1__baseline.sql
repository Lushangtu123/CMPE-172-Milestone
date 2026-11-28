-- Baseline schema. Every statement is CREATE ... IF NOT EXISTS, so it is safe on a database
-- that already has these tables (existing deployments are baselined at version 0 and this
-- script then only creates what is missing). Never edit an applied migration; add a new one.

CREATE TABLE IF NOT EXISTS users (
 user_id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100) NOT NULL,
 email VARCHAR(255) NOT NULL, password_hash VARCHAR(255) NOT NULL, role VARCHAR(20) NOT NULL,
 CONSTRAINT uq_users_email UNIQUE(email), CONSTRAINT ck_users_role CHECK(role IN ('CUSTOMER','PROVIDER'))
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS providers (
 provider_id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, bio VARCHAR(1000),
 CONSTRAINT fk_providers_user FOREIGN KEY(user_id) REFERENCES users(user_id), CONSTRAINT uq_providers_user UNIQUE(user_id)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS services (
 service_id BIGINT AUTO_INCREMENT PRIMARY KEY, provider_id BIGINT NOT NULL, name VARCHAR(150) NOT NULL,
 description VARCHAR(1000), duration_minutes INT NOT NULL,
 CONSTRAINT fk_services_provider FOREIGN KEY(provider_id) REFERENCES providers(provider_id),
 CONSTRAINT ck_services_duration CHECK(duration_minutes > 0)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS availability_slots (
 slot_id BIGINT AUTO_INCREMENT PRIMARY KEY, service_id BIGINT NOT NULL,
 start_time TIMESTAMP NOT NULL, end_time TIMESTAMP NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE,
 CONSTRAINT fk_slots_service FOREIGN KEY(service_id) REFERENCES services(service_id),
 CONSTRAINT ck_slots_time CHECK(end_time > start_time), CONSTRAINT uq_slots_service_window UNIQUE(service_id,start_time,end_time)
) ENGINE=InnoDB;
CREATE TABLE IF NOT EXISTS appointments (
 appointment_id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, slot_id BIGINT NOT NULL,
 status VARCHAR(20) NOT NULL, created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 active_slot_id BIGINT GENERATED ALWAYS AS (CASE WHEN status IN ('BOOKED','COMPLETED') THEN slot_id ELSE NULL END) STORED,
 CONSTRAINT fk_appointments_user FOREIGN KEY(user_id) REFERENCES users(user_id),
 CONSTRAINT fk_appointments_slot FOREIGN KEY(slot_id) REFERENCES availability_slots(slot_id),
 CONSTRAINT ck_appointment_status CHECK(status IN ('BOOKED','CANCELLED','COMPLETED')),
 CONSTRAINT uq_appointment_active_slot UNIQUE(active_slot_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS notification_outbox (
 event_id VARCHAR(120) PRIMARY KEY, recipient VARCHAR(255) NOT NULL,
 type VARCHAR(40) NOT NULL, message VARCHAR(1000) NOT NULL,
 state VARCHAR(20) NOT NULL DEFAULT 'PENDING', attempts INT NOT NULL DEFAULT 0,
 next_attempt_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
 created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP, last_error VARCHAR(100),
 CONSTRAINT ck_outbox_state CHECK (state IN ('PENDING','SENT','FAILED'))
);
CREATE TABLE IF NOT EXISTS notification_receipts (
 event_id VARCHAR(120) PRIMARY KEY, payload_hash VARCHAR(64) NOT NULL,
 recipient VARCHAR(255) NOT NULL, type VARCHAR(40) NOT NULL, message VARCHAR(1000) NOT NULL,
 received_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ai_chat_threads (
 thread_id BIGINT AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 title VARCHAR(160) NOT NULL,
 updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
 CONSTRAINT fk_chat_thread_user FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
 INDEX idx_chat_thread_owner (user_id, updated_at, thread_id)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ai_chat_messages (
 message_id BIGINT AUTO_INCREMENT PRIMARY KEY,
 thread_id BIGINT NOT NULL,
 role VARCHAR(12) NOT NULL,
 body TEXT NOT NULL,
 CONSTRAINT ck_chat_message_role CHECK (role IN ('user', 'assistant')),
 CONSTRAINT fk_chat_message_thread FOREIGN KEY (thread_id) REFERENCES ai_chat_threads(thread_id) ON DELETE CASCADE,
 INDEX idx_chat_message_thread (thread_id, message_id)
) ENGINE=InnoDB;
