# TutorConnect cloud deployment

The React frontend is built for Vercel, the Spring Boot container for Railway, and the database for AWS RDS MySQL 8.4. Run one backend replica: authentication sessions, pending AI confirmations and the bounded model context are held in memory. Saved conversations, appointments and the outbox are persisted in MySQL. A backend restart signs users out and discards unconfirmed proposals.

## AWS RDS

Use a Single-AZ `db.t4g.micro` with 20 GiB storage for the portfolio demo. Disable storage autoscaling and optional paid add-ons. Keep encryption and automated backups enabled. Free-plan credit balances and expiry must be checked in the actual AWS account; this configuration consumes credits and is not a promise of indefinite free hosting.

Create the `tutorconnect` database and a dedicated security group. When the backend is outside AWS, a public RDS endpoint still needs a restrictive inbound rule for MySQL port 3306. Initially allow only the administrator's current IP (`/32`). Add the backend's specific outbound IP when known. Never allow `0.0.0.0/0` inbound. Railway static outbound IP availability depends on the plan; a changing trial egress address requires updating this rule, and may make Railway unsuitable for a stable free deployment.

Create an ignored `.env.rds-admin` file locally:

```dotenv
AWS_REGION=us-east-2
RDS_HOSTNAME=your-instance.us-east-2.rds.amazonaws.com
RDS_PORT=3306
RDS_DB_NAME=tutorconnect
RDS_USERNAME=tutoradmin
RDS_PASSWORD=your-master-password
```

Protect this file with `chmod 600 .env.rds-admin`. With Docker running, initialize a new database:

```sh
python3 scripts/bootstrap-rds.py --demo-data
```

This explicitly opts into inserting the public demo accounts into an empty database. Omit `--demo-data` to initialize the schema without demo users. The script verifies the AWS TLS certificate and hostname, creates the application user with database-scoped privileges and SSL required, and saves generated app credentials to ignored `.env.rds` with mode 600. It never drops tables or resets an existing user's password. The app needs CREATE/INDEX/REFERENCES for its Flyway migrations (see below); it has no global database privileges and no ALTER or DROP privilege. Keep the master credentials out of Railway.

The Docker build downloads AWS's regional public CA bundle and builds `/app/rds-ca.p12`. The `rds` profile uses Connector/J `sslMode=VERIFY_IDENTITY` and UTC database sessions. For another supported US region set `AWS_REGION` when running the truststore script; a Docker build for a different region should use that region's bundle too.

## Database migrations

Flyway owns the schema. Migrations live in `src/main/resources/db/migration/{mysql,h2}` and run at application startup.

- `V1__baseline` is the full schema written as `CREATE TABLE IF NOT EXISTS`.
- `V2__slot_listing_index` adds `idx_slots_active_start` for the public session list.
- `V3__scheduler_locks` adds the `shedlock` table, so scheduled jobs run on one instance at a time.
- `V4__http_sessions` adds `SPRING_SESSION` and `SPRING_SESSION_ATTRIBUTES` (Spring Session JDBC), so sign-ins survive deploys and restarts. It needs the CREATE, INDEX and REFERENCES privileges the app user already has. Expired sessions are deleted by the app every minute.

**First deploy onto an existing database (created before Flyway).** Flyway sees tables without a history table, records a baseline at version 0, then runs V1 and V2. V1 only reports "table already exists" for each existing table; it changes no existing table and no row. The visible effects are a new `flyway_schema_history` table and the new index. Both need only the CREATE and INDEX privileges the app user already has. This path was tested on MySQL with an account holding exactly the grants above. All rows were preserved, and a second startup reported "Schema is up to date". Take an RDS snapshot before the first deploy anyway.

**Adding a change:** add a new `V<n>__description.sql` for both vendors. Never edit a migration that has already run, because Flyway rejects changed checksums. A migration that needs ALTER or DROP cannot run as the app user; see the next section for the pattern.

### Manual step: TIMESTAMP → DATETIME (before 2038)

MySQL `TIMESTAMP` columns stop at 2038-01-19 03:14:07 UTC. The app user cannot ALTER tables, so this change is not an automatic migration. Run it once with the master credentials, in a quiet period. The tables are small, but each ALTER copies its table and briefly blocks writes.

1. Take a manual RDS snapshot.
2. Connect as the master user to the `tutorconnect` database. Use UTC for the session, because the conversion reads each TIMESTAMP in the session time zone:

   ```sql
   SET time_zone = '+00:00';
   SELECT slot_id, start_time, end_time FROM availability_slots ORDER BY slot_id LIMIT 5;  -- note these

   ALTER TABLE availability_slots MODIFY start_time DATETIME NOT NULL, MODIFY end_time DATETIME NOT NULL;
   ALTER TABLE appointments MODIFY created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;
   ALTER TABLE notification_outbox MODIFY next_attempt_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                   MODIFY created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;
   ALTER TABLE notification_receipts MODIFY received_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP;
   ALTER TABLE ai_chat_threads MODIFY updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6);

   SELECT slot_id, start_time, end_time FROM availability_slots ORDER BY slot_id LIMIT 5;  -- must match
   SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = 'tutorconnect' AND DATA_TYPE = 'timestamp' AND TABLE_NAME <> 'flyway_schema_history';  -- expect 0
   ```

3. No restart is needed. The app already reads and writes these columns as UTC, and its connections force a UTC session, so `CURRENT_TIMESTAMP` defaults stay UTC.

These statements were rehearsed on a copy of the pre-Flyway schema with seeded data. Values were identical before and after, the double-booking guard (`active_slot_id` and its unique key) was unchanged, and the app ran normally afterwards.

New environments still start from the V1 baseline, so they keep `TIMESTAMP` until the same change ships as a migration. When you want them in sync, add it as the next free version (`V5`). Before deploying it, grant ALTER to the app user (`GRANT ALTER ON tutorconnect.* TO 'tutorconnect'@'%';`); revoke the grant afterwards. On a database already converted by hand, that migration's statements leave the columns as they are.

## Demo data

`src/main/resources/demo-data.sql` adds a richer demo on top of `seed.sql`:
- 3 more tutors (Spanish, programming, chemistry) and 1 more student
- 7 more subjects
- about two weeks of upcoming times on clean UTC hours
- past, cancelled and booked sessions, so the demo accounts have a history

All accounts use the demo password `TutorDemo123!`. The local H2 demo and a fresh Docker Compose database load it automatically; tests use `seed.sql` only. The file is generated by `scripts/make-demo-data.py`.

The SQL uses no fixed IDs. Every row is matched by a natural key (email, tutor and subject, subject and start time) and inserted only if missing, so it is safe on a database that already has data. Running it again on the same day adds nothing; on a later day it adds that day's upcoming times.

To load it into RDS:

```sh
python3 scripts/load-demo-data.py           # dry run: shows what would be added, then rolls back
python3 scripts/load-demo-data.py --apply   # commits
```

The script reads the app credentials from the ignored `.env.rds`, verifies the AWS certificate and hostname, and needs only the app user's INSERT privilege. Your computer's IP must be allowed by the RDS security group.

## Railway backend

Create an empty Railway service, connect this repository and select the `main` branch before deploying. Set the builder to Dockerfile, the healthcheck path to `/health`, the healthcheck timeout to 180 seconds, replicas to 1, and restart-on-failure retries to 3. Configure the variables from `.env.rds` using Railway's private variable editor. No database password or Gemini key belongs in git or frontend variables.

Railway's current dashboard says new services cannot use the deprecated `railway.json` Config as Code format. These deployment settings are configured in the dashboard; a future IaC setup should use the current `.railway/railway.ts` workflow rather than adding a legacy JSON file.

Required variables:

- `SPRING_PROFILES_ACTIVE=rds`
- `RDS_HOSTNAME`, `RDS_PORT=3306`, `RDS_DB_NAME=tutorconnect`
- `RDS_USERNAME=tutorconnect`, generated `RDS_PASSWORD`
- generated `NOTIFICATION_SERVICE_TOKEN`
- `AI_ENABLED=false` until a valid Gemini key is configured
- optional `METRICS_TOKEN`: enables `GET /actuator/prometheus` with `Authorization: Bearer <token>`. Without it, the endpoint refuses every request.

Optional Redis cache for the open-session list: add a Redis service in the same Railway project, then set `CACHE_TYPE=redis` and `REDIS_URL` to the Redis service's URL variable (Railway's reference syntax, for example `${{Redis.REDIS_URL}}`). `CACHE_AVAILABILITY_TTL` (default `30s`) sets how long a listing may be served. Without these variables the cache is off and every listing reads MySQL. Redis is never required: `/health` checks only the database, and if Redis fails the app falls back to MySQL.

To enable AI, set `AI_ENABLED=true`, `GEMINI_API_KEY`, `GEMINI_CHAT_MODEL=gemini-3.1-flash-lite`, `GEMINI_EMBEDDING_MODEL=gemini-embedding-001` and `AI_REMINDERS_ENABLED=true`. The notification transport remains a local demo sink; it does not send real email. Railway supplies `PORT`, and the RDS profile uses secure cookies and forwarded HTTPS headers. Generate an HTTPS service domain and wait for `/health` to pass before connecting the frontend. Review Railway's remaining trial credits and enforce spending limits in the workspace settings.

For the initial IP allowlist setup, optionally set `RDS_REPORT_EGRESS=true` and `RDS_WAIT_FOR_NETWORK=true`, and allow a 900-second deployment healthcheck timeout. The entrypoint logs the service's current outbound IPv4 address using AWS's public IP-check endpoint and waits up to roughly seven minutes for the MySQL TCP port. Add that specific `/32` to RDS's security group. The subsequent JDBC connection still verifies TLS, credentials and database access. These diagnostics are off by default. Remove the diagnostic variables after setup when using a stable outbound IP; changing trial egress may require repeating the allowlist step. A different destination or connection can use a different shared egress address, so a one-time trial IP probe is not a substitute for a static IP when stable hosting is required.

## Vercel frontend

Import the repository as a new project. Set the root directory to `frontend`, select Node.js 24 and use the checked-in `vercel.json`. Keep the framework preset **Other** so the Build Output API configuration controls routing.

Set the build environment variable `BACKEND_URL` to the HTTPS origin of the healthy Railway service, for example `https://your-backend.up.railway.app`. It must not contain a path, credentials or query string. The build fails if this variable is absent or invalid. Run `npm run build:vercel` to produce `.vercel/output`.

The generated routes proxy `/api/*`, `/login` and `/logout` to Spring Boot. The browser sees same-origin requests, so session cookies work without cross-site cookies or permissive CORS. Session/API responses use `private, no-store`. Static assets are cached by their content hash, and other paths fall back to the SPA entry point. No RDS credentials or Gemini keys are bundled into JavaScript.

Vercel Web Analytics is mounted once at the React application root. Enable Web Analytics in the Vercel project's Analytics tab, then deploy and visit the site to collect page views, including client-side navigation. Local Vite development uses the analytics development mode. No custom events are configured.

Before sharing a link, verify HTTPS login, customer/provider role checks, one booking and cancellation, saved chat history, and the explicit AI confirmation flow using a configured model. Test MySQL concurrency against the dedicated local `tutorconnect_test` database; never point the reset-based test profile at RDS's application database.
