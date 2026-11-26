# FORGE — Distributed Task Scheduling & Systems Engineering Platform

FORGE is a polyglot, full-stack platform that runs tasks under a **native C++20 scheduling engine** and exposes, secures, observes and benchmarks that engine through a **Java 17 / Spring Boot** control plane, a **Scala 3** security-analysis service, **PostgreSQL + Redis** persistence, and a **React + TypeScript** real-time dashboard.

It is built as an end-to-end study of how operating-system scheduling theory, database storage internals, and production backend practices (auth, rate limiting, migrations, CI, containers) fit together in one system. Seven classic scheduling policies plus an adaptive selector are implemented natively and can be compared against each other live, on synthetic workloads, from the UI.

> **Repository:** [Raghav0079/FORGE](https://github.com/Raghav0079/FORGE) · **Languages:** C++20, Java 17, Scala 3, TypeScript · **Orchestration:** Docker Compose · **CI:** GitHub Actions

---

## Table of Contents

1. [Highlights](#highlights)
2. [Architecture](#architecture)
3. [Components in Depth](#components-in-depth)
4. [Scheduling Policies](#scheduling-policies)
5. [Task Lifecycle](#task-lifecycle)
6. [Storage & Telemetry Internals](#storage--telemetry-internals)
7. [Security Model](#security-model)
8. [Data Model & Migrations](#data-model--migrations)
9. [API Reference](#api-reference)
10. [Quick Start](#quick-start)
11. [Local Development & Testing](#local-development--testing)
12. [Continuous Integration](#continuous-integration)
13. [Repository Structure](#repository-structure)
14. [Design Decisions & Trade-offs](#design-decisions--trade-offs)
15. [Known Limitations & Roadmap](#known-limitations--roadmap)
16. [Contributing](#contributing)
17. [License](#license)

---

## Highlights

- **Native scheduling core.** A multi-threaded C++20 worker pool with a thread-safe task queue and a TCP socket server, implementing FCFS, SJF, SRTF, Priority, Round-Robin, MLQ and MLFQ (with aging). Built with CMake and tested with CTest.
- **Adaptive policy selection.** The backend picks a scheduling policy at runtime from queue depth, burst duration and worker load, rather than fixing one algorithm up front.
- **Live benchmarking.** Operators can trigger synthetic workloads across all policies and compare waiting time, turnaround time and throughput through the API and dashboard.
- **Hand-built storage internals.** A page-based **LRU buffer pool manager** and a custom **B-Tree / hash index** for priority and status lookups, instrumented with Micrometer for hit-ratio and query-latency telemetry.
- **Dedicated security service.** A Scala 3 service that detects brute-force login bursts, rate-limit abuse and suspicious payloads, and persists security events.
- **Production-style backend.** Stateless JWT authentication with refresh tokens, role-based access control, token-bucket rate limiting (Redis-backed with local fallback), a read-through cache, versioned Flyway migrations and worker heartbeat-based fault recovery.
- **One-command deployment.** Multi-stage Docker builds, health checks and a single `docker compose up --build -d` for the full stack, with CI across all four language toolchains.

---

## Architecture

FORGE is split into four runtime tiers. The Spring Boot backend is the only component the browser talks to; it fans out to the others.

| Tier | Component | Talks to | Protocol |
| --- | --- | --- | --- |
| Presentation | React + TypeScript dashboard ([`frontend/`](https://github.com/Raghav0079/FORGE/tree/main/frontend)) | Spring Boot backend | HTTP/REST with JWT |
| Control plane | Spring Boot backend ([`backend/`](https://github.com/Raghav0079/FORGE/tree/main/backend)) | C++ core, Scala security service, PostgreSQL, Redis | TCP socket IPC (port `9090`), internal audit events, JDBC/JPA |
| Execution | C++20 core engine ([`core/`](https://github.com/Raghav0079/FORGE/tree/main/core)) | Backend only | TCP socket on `9090` |
| Security & persistence | Scala service ([`security/`](https://github.com/Raghav0079/FORGE/tree/main/security)), PostgreSQL, Redis | Backend | Audit events; JDBC; Redis protocol |

**Request flow (task submission to completion).** The dashboard submits a task to the backend with a JWT. The backend authenticates and authorizes the caller, applies rate limiting, persists the task in PostgreSQL, and — when an operator or admin queues it — dispatches it over TCP to the C++ core. The core's worker pool executes it under the selected policy and reports timing metrics back; the backend updates task state and aggregates scheduler metrics. Security-relevant events (failed logins, rate-limit hits, payload anomalies) are forwarded to the Scala service for analysis and logging.

**Why this shape.** Scheduling is latency-sensitive and CPU-bound, so it lives in native code. Business logic, auth and persistence live in the JVM where the ecosystem is strongest. Threat analysis is isolated in its own service so detection logic can evolve and fail independently of the request path.

---

## Components in Depth

### Systems Core — [`core/`](https://github.com/Raghav0079/FORGE/tree/main/core)

C++20, CMake, CTest. Provides a multi-threaded worker pool, a thread-safe task queue, a TCP server on port `9090`, and the low-level scheduling implementations. The executable takes the port and worker-thread count as arguments (for example `forge_core.exe 9090 4`).

### Application Backend — [`backend/`](https://github.com/Raghav0079/FORGE/tree/main/backend)

Java 17, Spring Boot, Maven. Owns the REST API, task lifecycle orchestration, adaptive policy selection, live benchmarking against the C++ core, worker heartbeat monitoring with fault recovery, JWT auth/RBAC, rate limiting and caching. Spring Boot Actuator exposes health at `/actuator/health`.

### Storage & Telemetry — `backend/.../storage`

Custom database-internals layer (see [Storage & Telemetry Internals](#storage--telemetry-internals)): LRU buffer pool, B-Tree / hash index, and Micrometer-based latency instrumentation.

### Security Layer — [`security/`](https://github.com/Raghav0079/FORGE/tree/main/security)

Scala 3 with sbt. Real-time anomaly and threat detection plus persistent security event logging.

### Persistence & Cache — `backend/.../db`

PostgreSQL with versioned UUID-keyed Flyway migrations (`V1`–`V5`), Redis for distributed read-through caching and atomic rate-limit buckets.

### Web Dashboard — [`frontend/`](https://github.com/Raghav0079/FORGE/tree/main/frontend)

React, TypeScript, Tailwind. Live worker and queue monitor, task submission, real-time execution visualizer, benchmark comparison charts, security alerts and database telemetry views.

### Infrastructure — root and [`.github/workflows/`](https://github.com/Raghav0079/FORGE/tree/main/.github/workflows)

Docker, Docker Compose, GitHub Actions. Multi-stage builds, automated health checks and CI spanning Maven, CMake, sbt and npm.

---

## Scheduling Policies

| Policy | Preemptive | Selection rule | Typical strength | Typical weakness |
| --- | --- | --- | --- | --- |
| **FCFS** | No | Arrival order | Simple, fair by arrival | Convoy effect behind long jobs |
| **SJF** | No | Shortest burst first | Minimizes average waiting time | Starvation of long jobs; needs burst estimates |
| **SRTF** | Yes | Shortest remaining time | Optimal average waiting time among these | Starvation; frequent context switches |
| **Priority** | Per implementation | Highest priority first | Honors business importance | Starvation of low priority without aging |
| **Round-Robin** | Yes (time quantum) | Cyclic, fixed quantum | Good responsiveness, no starvation | Throughput sensitive to quantum size |
| **MLQ** | Per queue | Fixed queues by class | Separates workload classes | Rigid; no movement between queues |
| **MLFQ** | Yes | Feedback queues with **aging** | Adapts to job behavior, mitigates starvation | More parameters to tune |
| **Adaptive** | — | Chosen at runtime from queue depth, burst duration and worker load | Workload-aware without manual tuning | Policy choice is itself a heuristic to validate |

The strengths and weaknesses above are the standard textbook trade-offs for each algorithm; the specific tuning (quantum size, queue count, aging interval, adaptive thresholds) lives in the core and backend source.

Compare policies on identical synthetic workloads via `POST /api/benchmarks/run`, and read aggregated results from `GET /api/metrics/scheduler`.

---

## Task Lifecycle

Tasks move through `CREATED` → `QUEUED` → `RUNNING` → `COMPLETED`.

- **CREATED** — submitted via `POST /api/tasks` with priority, burst time and algorithm; persisted in PostgreSQL.
- **QUEUED** — dispatched by an operator or admin via `POST /api/tasks/{id}/queue`, which sends it over TCP to the C++ core.
- **RUNNING** — picked up by a worker thread under the selected policy.
- **COMPLETED** — timing metrics (waiting time, turnaround time) are recorded and returned by `GET /api/tasks/{id}`.

Worker nodes send heartbeats; the backend uses them to detect failed workers and recover their in-flight work. Worker state is visible at `GET /api/workers`.

---

## Storage & Telemetry Internals

Rather than relying only on the ORM, FORGE includes a small database-internals layer in the backend:

- **Page-based LRU Buffer Pool Manager.** Caches fixed-size pages in memory and evicts the least recently used page when full, the same core idea used by relational database engines.
- **B-Tree / Hash Index.** Custom indexes for priority and status lookups, so hot scheduling queries avoid full scans. A B-Tree supports ordered/range access (for example by priority); a hash index supports O(1) average equality lookups (for example by status).
- **Telemetry via Micrometer.** Buffer pool hit ratio, index query latency and connection latency are instrumented and exposed at `GET /api/metrics/database` and in the dashboard.

This layer doubles as a learning artifact and as a measurable component: its hit ratio and latency are observable under the same benchmark load as the scheduler.

---

## Security Model

**Authentication.** Stateless JWT access tokens with refresh tokens (`/api/auth/login`, `/api/auth/refresh`). No server-side session state.

**Authorization (RBAC).**

| Role | Capabilities |
| --- | --- |
| `ROLE_USER` | Register, authenticate, submit tasks, read own task status and metrics |
| Operator | Everything above, plus queue tasks, run benchmarks, inspect workers |
| Admin | Everything above, plus list registered users |

**Rate limiting.** Token-bucket limiter backed by atomic Redis operations, with a local in-memory fallback.

**Threat detection.** The Scala service analyzes audit events for brute-force login bursts, rate-limit abuse and suspicious payloads, and persists security events for review in the dashboard's alerts view.

**Operational hygiene.** Database credentials are supplied via environment variables (for example `PGPASSWORD`) rather than committed to the repository.

---

## Data Model & Migrations

Schema changes are managed by **Flyway** with five versioned migrations (`V1`–`V5`). Primary keys are **UUIDs**, which avoids sequential ID enumeration and suits a distributed setting. Spring Data JPA/JDBC accesses PostgreSQL; Redis holds cache entries and rate-limit buckets.

---

## API Reference

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `POST` | `/api/auth/register` | Public | Register a new user (`ROLE_USER`) |
| `POST` | `/api/auth/login` | Public | Authenticate and receive JWT access and refresh tokens |
| `POST` | `/api/auth/refresh` | Public | Refresh an expired access token |
| `POST` | `/api/tasks` | Authenticated | Submit a task with priority, burst time and algorithm |
| `POST` | `/api/tasks/{id}/queue` | Operator / Admin | Dispatch a task over TCP to the C++ core |
| `GET` | `/api/tasks/{id}` | Authenticated | Task status and execution timing metrics |
| `POST` | `/api/benchmarks/run` | Operator / Admin | Run live synthetic workloads across scheduling algorithms |
| `GET` | `/api/metrics/scheduler` | Authenticated | Aggregated waiting time, turnaround time and throughput |
| `GET` | `/api/metrics/database` | Authenticated | LRU buffer pool hit ratio and index query latency |
| `GET` | `/api/workers` | Operator / Admin | Active worker nodes and heartbeat states |
| `GET` | `/api/users` | Admin | Registered users |
| `GET` | `/actuator/health` | Public | Backend health check |

Authenticated endpoints expect `Authorization: Bearer <access_token>`.

---

## Quick Start

**Prerequisites:** Docker and Docker Compose.

```bash
git clone https://github.com/Raghav0079/FORGE.git
cd FORGE
docker compose up --build -d
```

| Service | URL |
| --- | --- |
| Web dashboard | `http://localhost:3000` |
| Spring Boot API | `http://localhost:8080` |
| Health check | `http://localhost:8080/actuator/health` |
| C++ core (IPC) | `localhost:9090` |

Stop the stack with `docker compose down`.

---

## Local Development & Testing

The commands below follow the repository's Windows/PowerShell workflow; on Linux or macOS use the bash equivalents noted inline.

### 1. C++20 core (`core/`)

Requires a C++20 compiler and CMake.

```bash
cmake -S core -B core/build
cmake --build core/build --config Release
ctest --test-dir core/build --output-on-failure

# Run on port 9090 with 4 worker threads
# Windows:      .\core\build\Release\forge_core.exe 9090 4
# Linux/macOS:  ./core/build/forge_core 9090 4
```

### 2. Spring Boot backend (`backend/`)

Requires JDK 17 and PostgreSQL on port `5432` with a database named `forge_db`.

```powershell
cd backend
$env:PGPASSWORD = "your-postgres-password"   # bash: export PGPASSWORD=...
.\mvnw.cmd test                              # bash: ./mvnw test
.\mvnw.cmd spring-boot:run                   # bash: ./mvnw spring-boot:run
```

### 3. Scala security service (`security/`)

Requires JDK and sbt.

```bash
cd security
sbt test
sbt run
```

### 4. React frontend (`frontend/`)

Requires Node.js and npm.

```bash
cd frontend
npm install
npm test
npm run build
npm run dev
```

### 5. End-to-end health check

```powershell
$env:PGPASSWORD = "your-postgres-password"
powershell -ExecutionPolicy Bypass -File .\scripts\test-system.ps1
```

The script in [`scripts/`](https://github.com/Raghav0079/FORGE/tree/main/scripts) verifies that the full pipeline is healthy end to end.

---

## Continuous Integration

[GitHub Actions](https://github.com/Raghav0079/FORGE/tree/main/.github/workflows) builds and tests all four toolchains: Maven (backend), CMake/CTest (core), sbt (security) and npm (frontend). Because a change in one tier can break the contract with another (for example the TCP protocol between backend and core), CI covering every language in one pipeline is a core part of the design.

---

## Repository Structure

| Path | Purpose |
| --- | --- |
| [`backend/`](https://github.com/Raghav0079/FORGE/tree/main/backend) | Java 17 / Spring Boot application, storage internals and Flyway migrations |
| [`core/`](https://github.com/Raghav0079/FORGE/tree/main/core) | Native C++20 scheduling engine, worker pool and TCP socket server |
| [`security/`](https://github.com/Raghav0079/FORGE/tree/main/security) | Scala security analysis and audit-logging service |
| [`frontend/`](https://github.com/Raghav0079/FORGE/tree/main/frontend) | React + TypeScript monitoring and control dashboard |
| [`scripts/`](https://github.com/Raghav0079/FORGE/tree/main/scripts) | PowerShell end-to-end verification and health-check scripts |
| [`.github/workflows/`](https://github.com/Raghav0079/FORGE/tree/main/.github/workflows) | CI pipeline |
| [`docker-compose.yml`](https://github.com/Raghav0079/FORGE/blob/main/docker-compose.yml) | Full-stack multi-container orchestration |

---

## Design Decisions & Trade-offs

- **Polyglot by intent.** Each language is used where it is strongest: C++ for the scheduler's hot path, Java for the service layer, Scala for the detection logic. The cost is a heavier toolchain and more integration surface, accepted in exchange for realistic systems exposure.
- **TCP socket IPC instead of an RPC framework.** A plain socket keeps the core dependency-free and makes the wire protocol explicit and easy to reason about. The trade-off is that framing, versioning and error handling are hand-maintained.
- **Custom storage layer alongside the ORM.** Building a buffer pool and indexes is deliberate: it exposes database internals and produces measurable telemetry. It is not intended to replace PostgreSQL for primary persistence.
- **Stateless JWT.** Horizontal scaling is simple because no session affinity is needed; revocation is the usual trade-off and is mitigated with short-lived access tokens plus refresh tokens.
- **Redis with a local fallback for rate limiting.** Atomic Redis buckets give correct limits across instances; the local fallback keeps the limiter functional if Redis is unavailable, at the cost of per-instance limits during degradation.
- **Separate security service.** Detection logic is isolated from the request path so it can be developed, tested and scaled independently.

---

## Known Limitations & Roadmap

Proposed next steps to harden the project:

- Add a repository description, topics and a license (none are currently set).
- Document the C++ ↔ backend wire protocol (message framing, fields, error codes) in a `docs/protocol.md`.
- Publish reference benchmark results (workload definition, hardware, per-policy waiting time, turnaround time and throughput) so the comparison claims are reproducible.
- Add Linux/macOS parity for the verification script (a bash counterpart to `scripts/test-system.ps1`).
- Add TLS between services and secrets management for non-local deployments.
- Add distributed tracing (for example OpenTelemetry) across backend, core and security service.
- Publish container images from CI and add dependency/security scanning.

---

## Contributing

Issues and pull requests are welcome. Please keep changes scoped to a single tier where possible, run the relevant test suite (`ctest`, `mvnw test`, `sbt test` or `npm test`) before opening a PR, and describe any change to the backend ↔ core protocol explicitly.

---

## License

No license file is currently present in the repository. Add one (for example MIT or Apache-2.0) before accepting external contributions or reuse.
