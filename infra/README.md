# Interview Assistant Infrastructure

This directory runs the production-shaped Compose stack: MySQL, Redis, Kafka,
Canal, the Spring Boot backend, and the React/Nginx frontend. Elasticsearch is
an explicit optional search profile so a disabled search integration cannot
block the application from starting.

## Start the baseline stack

1. Install Docker Engine and the Docker Compose plugin.
2. Copy `.env.example` to `.env`, then replace every `change-me-*` value with
   strong, deployment-specific secrets. Keep `.env` out of source control.
3. From `infra/`, run:

```powershell
Copy-Item .env.example .env
# Edit .env before continuing.
docker compose up -d --build
docker compose ps
```

The first MySQL volume creation runs `schema.sql` and `seed.sql`. `infra/schema.sql`
is the sole canonical relational schema; the Spring Boot application explicitly
disables classpath SQL initialization so a second, stale schema script cannot
alter an existing database. The seed data contains preset technology knowledge
and interview questions; production does not rely on a seeded administrator
account. For a manually provisioned MySQL instance, apply `infra/schema.sql`
before starting the backend. To run the idempotent seed script again from
PowerShell:

```powershell
Get-Content -Raw .\seed.sql | docker compose exec -T mysql sh -c 'mysql -u root -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"'
```

Use `docker compose logs --tail 100 backend` for startup diagnostics. Once it
is healthy, the frontend is at `http://localhost:${FRONTEND_PORT}` and the
backend health endpoint is `http://localhost:${BACKEND_PORT}/actuator/health`.
From a PowerShell host, `Invoke-WebRequest http://localhost:8080/actuator/health`
is a simple smoke check when the default port is used.

## Optional search profile

Elasticsearch is intentionally disabled by default (`ELASTICSEARCH_ENABLED=false`)
and is not a backend `depends_on` prerequisite. To enable the Elasticsearch
vector/index adapter, first set `ELASTICSEARCH_ENABLED=true` in `.env`, then run:

```powershell
docker compose --profile search up -d --build
docker compose --profile search ps
```

The backend receives `ELASTICSEARCH_URL=http://elasticsearch:9200`. It can
start before Elasticsearch is healthy; indexing calls are best-effort until the
search service is ready. Hosts running the search profile need
`vm.max_map_count=262144` and additional memory. The default Elasticsearch heap
is 512 MB and can be changed with `ES_JAVA_OPTS`.

## Runtime wiring

### Multi-tenant workspace databases

The control database stores users, tenants, membership, workspace registry and
encrypted LLM credentials. Each new job workspace receives a database named
with the `interview_ws_` prefix and an isolated database user. Set
`WORKSPACE_PROVISIONING_ENABLED=true`, `WORKSPACE_DB_ADMIN_URL`,
`WORKSPACE_DB_ADMIN_USERNAME`, `WORKSPACE_DB_ADMIN_PASSWORD`,
`WORKSPACE_DB_HOST`, `WORKSPACE_DB_PORT`, and a separate
`WORKSPACE_ENCRYPTION_KEY` before enabling workspace creation. Existing
databases receive the control-plane tables through Flyway when
`FLYWAY_ENABLED=true`.

- The backend uses `mysql:3306`, `redis:6379`, and `kafka:9092` inside the
  Compose network. Redis authentication is passed with Spring Boot's
  `SPRING_DATA_REDIS_PASSWORD`, not only to the Redis server process.
- Kafka uses the `interview-assistant.events` topic by default. The one-shot
  `kafka-init` service creates it before the backend starts, while the MySQL
  outbox relay is controlled by `KAFKA_ENABLED` and `OUTBOX_ENABLED`.
- Redis-backed refresh-session and question-cache behavior is controlled by
  `SESSION_REDIS_ENABLED` and `QUESTION_CACHE_REDIS_ENABLED`. Caffeine remains
  enabled as the local first-level cache by default.
- DeepSeek is disabled unless both `DEEPSEEK_ENABLED=true` and a real
  `DEEPSEEK_API_KEY` are supplied. `DEEPSEEK_BASE_URL` and `DEEPSEEK_MODEL`
  are configurable for compatible deployments.
- Original resume PDFs are only sent to object storage after all four
  `APP_OSS_*` values are configured. Without them, extracted resume text is
  still persisted in MySQL.
- Redisson distributed locking is opt-in (`REDISSON_ENABLED=true`); until
  then the application uses a no-op lock implementation. The Redis address
  falls back to `REDISSON_ADDRESS`, then to `redis:6379` with
  `SPRING_DATA_REDIS_PASSWORD`.
- The Canal TCP-to-Kafka bridge is opt-in (`CANAL_ENABLED=true` together with
  `KAFKA_ENABLED=true`). It connects to the bundled Canal container at
  `canal:11111` with the `CANAL_DESTINATION` instance (default `example`).
  Because Kafka auto topic creation is disabled, `CANAL_KAFKA_TOPIC` must be
  an already-provisioned topic; inside Compose it defaults to `KAFKA_TOPIC`.
- SMTP notifications are opt-in (`SMTP_ENABLED=true` with `SMTP_HOST`,
  `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_FROM`); until then the
  no-op notification service is active. There is no business wiring that
  sends email yet.

## Bootstrap the first administrator

Production mode has no default administrator password. For the initial launch,
set all three values in `.env` together:

```dotenv
APP_BOOTSTRAP_ADMIN_ENABLED=true
APP_BOOTSTRAP_ADMIN_EMAIL=admin@example.com
APP_BOOTSTRAP_ADMIN_PASSWORD=replace-with-a-long-unique-password
```

Deploy once, verify the account can sign in, then set
`APP_BOOTSTRAP_ADMIN_ENABLED=false` and redeploy. While enabled, startup
re-applies the configured administrator role and password, so it should not be
left enabled or committed to source control.

## Production notes

- Keep MySQL, Redis, Kafka, Elasticsearch, and Canal ports private behind the
  CVM firewall. Publish only the reverse proxy/frontend and any intentionally
  exposed API port; terminate TLS at the reverse proxy.
- Change all example passwords and generate a unique valid
  `KAFKA_KRAFT_CLUSTER_ID` for each new Kafka cluster. Do not reuse it with an
  existing Kafka data volume.
- `MYSQL_DATABASE` defaults to `interview_assistant`, matching the bundled
  Canal instance configuration. If it changes, update
  `canal/conf/example/instance.properties` before the first startup as well.
- The bundled Canal replication credentials are defined in both `schema.sql`
  and `canal/conf/example/instance.properties`. Replace those matching values
  before an internet-facing deployment, before the MySQL volume is initialized.
- Allocate at least 8 vCPU, 16 GB RAM, and 200 GB SSD for a single-CVM stack
  with Elasticsearch enabled. The baseline stack can use less, but production
  capacity should be measured against real imports and interview traffic.
- Back up MySQL with `mysqldump --single-transaction --routines --triggers` to
  durable object storage. Redis, Kafka, and Elasticsearch are operational
  accelerators and can be rebuilt from MySQL plus event/indexing workflows.
