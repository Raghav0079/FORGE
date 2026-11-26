```markdown
# FORGE — Distributed Systems & Custom Task Scheduling Platform

**FORGE** is a full-stack distributed systems engineering platform combining a native C++20 task scheduler, custom database storage and telemetry internals, a Scala security and threat-analysis service, a Java 17 / Spring Boot orchestration backend, PostgreSQL, Redis, and a React/TypeScript real-time dashboard[cite: 2].

---

## Architecture Overview

```text
                       ┌─────────────────────────┐
                       │   React + TS Dashboard  │
                       │      (frontend/)        │
                       └────────────┬────────────┘
                                    │ HTTP / REST + JWT
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                    Spring Boot Backend (backend/)                       │
│  • Stateless JWT Auth & RBAC       • Token Bucket Rate Limiter          │
│  • Adaptive Scheduler Manager      • Read-Through Cache (Redis/Local)   │
│  • Custom Storage Internals (LRU Buffer Pool & B-Tree/Hash Index)       │
└───┬───────────────────────────────┬─────────────────────────────────┬───┘
    │ TCP Socket IPC (Port 9090)    │ Internal Audit Events           │ JDBC / JPA / Flyway
    ▼                               ▼                                 ▼
┌───────────────────────┐   ┌───────────────────────┐   ┌─────────────────────────┐
│   C++20 Core Engine   │   │ Scala Security Service│   │ PostgreSQL & Redis      │
│       (core/)         │   │     (security/)       │   │                         │
│ • Thread Pool         │   │ • Threat Detection    │   │ • UUID Relational Schema│
│ • FCFS / SJF / RR     │   │ • Anomaly & DoS Audit │   │ • Distributed Cache     │
│ • Priority / SRTF     │   │ • Security Event Logs │   │ • Atomic Rate Buckets   │
│ • MLQ / MLFQ          │   └───────────────────────┘   └─────────────────────────┘
└───────────────────────┘

```

---

## Core Modules & Tech Stack

| Layer | Directory | Technologies | Key Responsibilities |
| --- | --- | --- | --- |
| **Systems Core** | `core/` | C++20, CMake, CTest | Multi-threaded worker pool, thread-safe task queue, TCP socket server (`9090`), and low-level implementations of **FCFS**, **SJF**, **Priority**, **Round-Robin**, **SRTF**, **MLQ**, and **MLFQ**.

 |
| **Application Backend** | `backend/` | Java 17, Spring Boot, Maven | REST APIs, task lifecycle orchestration (`CREATED` → `QUEUED` → `RUNNING` → `COMPLETED`), adaptive policy selection, live C++ benchmarking, and worker heartbeat fault recovery.

 |
| **Storage & Telemetry** | `backend/.../storage` | Java 17, Micrometer | Page-based **LRU Buffer Pool Manager**, custom **B-Tree / Hash Index** for priority/status lookups, and query/connection latency telemetry.

 |
| **Security Layer** | `security/` | Scala 3, sbt | Real-time threat and anomaly detection (brute-force login bursts, rate-limit abuse, payload auditing) and persistent security event logging.

 |
| **Persistence & Cache** | `backend/.../db` | PostgreSQL, Flyway, Redis | Versioned `UUID` database migrations (`V1`–`V5`), distributed read-through caching, and atomic Redis/local Token Bucket rate limiting.

 |
| **Web Dashboard** | `frontend/` | React, TypeScript, Tailwind | Live worker and queue monitor, task submission, real-time execution visualizer, benchmark comparison charts, security alerts, and DB telemetry.

 |
| **Infrastructure** | Root & `.github/` | Docker, Docker Compose, GitHub Actions | Multi-stage builds, automated health checks, and continuous integration across all four languages.

 |

---

## Repository Structure

```text
FORGE/
├── backend/                 # Java 17 / Spring Boot application, storage internals & Flyway migrations
├── core/                    # Native C++20 scheduling engine, worker pool & TCP socket server
├── security/                # Scala security analysis & audit logging microservice
├── frontend/                # React + TypeScript real-time monitoring & control dashboard
├── scripts/                 # PowerShell end-to-end verification & health-check scripts
├── .github/workflows/       # GitHub Actions CI pipeline (Maven, CMake, sbt, npm)
└── docker-compose.yml       # Full-stack multi-container orchestration

```

---

## Quick Start (Docker Compose)

1. **Clone the repository:**
```bash
git clone [https://github.com/Raghav0079/FORGE.git](https://github.com/Raghav0079/FORGE.git)
cd FORGE

```


2. **Launch the full stack:**
```bash
docker compose up --build -d

```


3. **Access the services:**
* **Web Dashboard:** `http://localhost:3000`
* **Spring Boot API:** `http://localhost:8080`
* **Actuator Health:** `http://localhost:8080/actuator/health`
* **C++ Core IPC Port:** `localhost:9090`



---

## Local Development & Running Tests

### 1. Native C++20 Scheduler (`core/`)

```powershell
cmake -S core -B core/build
cmake --build core/build --config Release
ctest --test-dir core/build --output-on-failure

# Start the core engine on port 9090 with 4 worker threads:
.\core\build\Release\forge_core.exe 9090 4

```

### 2. Spring Boot Backend (`backend/`)

Ensure PostgreSQL is running locally on port `5432` with database `forge_db`:

```powershell
cd backend
\$env:PGPASSWORD = "your-postgres-password"
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run

```

### 3. Scala Security Service (`security/`)

```powershell
cd security
sbt test
sbt run

```

### 4. React Frontend (`frontend/`)

```powershell
cd frontend
npm install
npm test
npm run build
npm run dev

```

### 5. End-to-End Pipeline Health Check

```powershell
\$env:PGPASSWORD = "your-postgres-password"
powershell -ExecutionPolicy Bypass -File .\scripts\test-system.ps1

```

---

## Key API Endpoints

| Method | Endpoint | Access | Description |
| --- | --- | --- | --- |
| `POST` | `/api/auth/register` | Public | Register a new user (`ROLE_USER`)

 |
| `POST` | `/api/auth/login` | Public | Authenticate and receive JWT access & refresh tokens

 |
| `POST` | `/api/auth/refresh` | Public | Refresh an expired access token |
| `POST` | `/api/tasks` | Authenticated | Submit a new task with priority, burst time, and algorithm

 |
| `POST` | `/api/tasks/{id}/queue` | Operator / Admin | Dispatch a task over TCP to the C++ core engine

 |
| `GET` | `/api/tasks/{id}` | Authenticated | Retrieve task status and execution timing metrics

 |
| `POST` | `/api/benchmarks/run` | Operator / Admin | Execute live synthetic workloads across scheduling algorithms

 |
| `GET` | `/api/metrics/scheduler` | Authenticated | Aggregated waiting time, turnaround time, and throughput

 |
| `GET` | `/api/metrics/database` | Authenticated | Custom LRU buffer pool hit ratio and index query latency

 |
| `GET` | `/api/workers` | Operator / Admin | Inspect active worker nodes and heartbeat states

 |
| `GET` | `/api/users` | Admin | Retrieve registered users

 |

---

## Scheduling Policies Supported

* **FCFS** — First-Come, First-Served


* **SJF** — Shortest Job First


* **SRTF** — Shortest Remaining Time First (preemptive)


* **Priority** — Priority-ordered execution


* **Round-Robin** — Time-sliced quantum execution


* **MLQ / MLFQ** — Multilevel Queue & Multilevel Feedback Queue with aging


* **Adaptive** — Dynamic runtime policy selection based on queue depth, burst duration, and worker load



```

```
