# FORGE native scheduler

## Build on Windows

From the repository root, use either MSVC or MinGW with CMake:

```powershell
cmake -S core -B core\build -G "Visual Studio 17 2022" -A x64
cmake --build core\build --config Release
core\build\Release\forge_core.exe 9090 4
```

With Ninja/MinGW, omit the generator and run:

```powershell
cmake -S core -B core\build
cmake --build core\build --config Release
core\build\forge_core.exe 9090 4
```

The arguments are `port` and `worker-count`; both default to `9090` and `4`.

## Java integration pipeline

1. Start PostgreSQL and create the database configured in
   `backend\src\main\resources\application.yml`.
2. Build and start the native engine.
3. Start Spring Boot:

   ```powershell
   Set-Location backend
   .\mvnw.cmd spring-boot:run
   ```

4. Submit and queue a task:

   ```powershell
   $body = @{
     name = "native scheduler smoke test"
     description = "Phase 2"
     payload = "{}"
     priority = 5
     executionTime = 250
     schedulingAlgorithm = "ROUND_ROBIN"
   } | ConvertTo-Json

   $task = Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/tasks `
     -ContentType "application/json" -Body $body
   Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/tasks/$($task.id)/queue"
   ```

5. Query the completed task and persisted execution metrics:

   ```powershell
   Invoke-RestMethod "http://localhost:8080/api/tasks/$($task.id)"
   Invoke-RestMethod "http://localhost:8080/api/tasks/$($task.id)/executions"
   ```

The Java client keeps a background TCP connection to the engine, queues submissions
while it reconnects, and consumes newline-delimited `TASK_COMPLETED` events. The
engine accepts `SUBMIT_TASK` and `HEARTBEAT` messages and emits
`TASK_DISPATCHED`, `TASK_COMPLETED`, and `METRICS_UPDATE` events.
