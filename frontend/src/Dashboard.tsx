import { useCallback, useEffect, useMemo, useState } from "react";
import type { FormEvent } from "react";
import {
  getSchedulerMetrics,
  getDatabaseMetrics,
  getSecurityAlerts,
  getSecurityAuditLogs,
  getTasks,
  getWorkers,
  queueTask,
  runBenchmark,
  submitTask,
} from "./api";
import type {
  BenchmarkResponse,
  DatabaseMetrics,
  ForgeTask,
  ForgeWorker,
  SchedulerMetrics,
  SecurityAlert,
  SecurityAuditLog,
} from "./api";

type DashboardProps = {
  role: string;
  onLogout: () => void;
};

const emptyMetrics: SchedulerMetrics = {
  queueLength: 0,
  completedTasks: 0,
  completedTasksPerSecond: 0,
  averageWaitingTimeMs: 0,
  averageTurnaroundTimeMs: 0,
  busyWorkers: 0,
  totalWorkers: 0,
  workerUtilizationPercent: 0,
};

const statusColor: Record<ForgeTask["status"], string> = {
  CREATED: "border-slate-600 bg-slate-800 text-slate-300",
  QUEUED: "border-amber-700/70 bg-amber-950/50 text-amber-300",
  RUNNING: "border-cyan-700/70 bg-cyan-950/50 text-cyan-300",
  COMPLETED: "border-emerald-700/70 bg-emerald-950/50 text-emerald-300",
  FAILED: "border-rose-700/70 bg-rose-950/50 text-rose-300",
  CANCELLED: "border-slate-700 bg-slate-900 text-slate-400",
};

export default function Dashboard({ role, onLogout }: DashboardProps) {
  const [tasks, setTasks] = useState<ForgeTask[]>([]);
  const [workers, setWorkers] = useState<ForgeWorker[]>([]);
  const [metrics, setMetrics] = useState(emptyMetrics);
  const [databaseMetrics, setDatabaseMetrics] = useState<DatabaseMetrics | null>(null);
  const [securityAlerts, setSecurityAlerts] = useState<SecurityAlert[]>([]);
  const [auditLogs, setAuditLogs] = useState<SecurityAuditLog[]>([]);
  const [benchmark, setBenchmark] = useState<BenchmarkResponse | null>(null);
  const [selectedTaskId, setSelectedTaskId] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [name, setName] = useState("");
  const [priority, setPriority] = useState(5);
  const [executionTime, setExecutionTime] = useState(500);
  const [algorithm, setAlgorithm] = useState("FCFS");

  const refresh = useCallback(async () => {
    const [taskResult, workerResult, metricsResult, databaseResult, alertResult, auditResult] = await Promise.allSettled([
      getTasks(),
      getWorkers(),
      getSchedulerMetrics(),
      getDatabaseMetrics(),
      getSecurityAlerts(),
      getSecurityAuditLogs(),
    ]);
    const failures: string[] = [];
    if (taskResult.status === "fulfilled") setTasks(taskResult.value);
    else failures.push(taskResult.reason instanceof Error ? taskResult.reason.message : "Tasks unavailable");
    if (workerResult.status === "fulfilled") setWorkers(workerResult.value);
    else failures.push(workerResult.reason instanceof Error ? workerResult.reason.message : "Workers unavailable");
    if (metricsResult.status === "fulfilled") setMetrics(metricsResult.value);
    else failures.push(metricsResult.reason instanceof Error ? metricsResult.reason.message : "Metrics unavailable");
    if (databaseResult.status === "fulfilled") setDatabaseMetrics(databaseResult.value);
    else failures.push(databaseResult.reason instanceof Error ? databaseResult.reason.message : "Database metrics unavailable");
    if (alertResult.status === "fulfilled") setSecurityAlerts(alertResult.value);
    else failures.push(alertResult.reason instanceof Error ? alertResult.reason.message : "Security alerts unavailable");
    if (auditResult.status === "fulfilled") setAuditLogs(auditResult.value);
    else failures.push(auditResult.reason instanceof Error ? auditResult.reason.message : "Audit log unavailable");
    setError(failures.join(" · "));
  }, []);

  useEffect(() => {
    void refresh();
    const interval = window.setInterval(() => void refresh(), 5000);
    return () => window.clearInterval(interval);
  }, [refresh]);

  const selectedTask = tasks.find((task) => task.id === selectedTaskId) ?? null;
  const timeline = useMemo(() => {
    const visible = tasks.slice(0, 8);
    if (visible.length === 0) return [];
    const starts = visible.map((task) => new Date(task.createdAt).getTime());
    const earliest = Math.min(...starts);
    const latest = Math.max(
      ...visible.map((task, index) => starts[index] + Math.max(task.executionTime, 100)),
    );
    const span = Math.max(latest - earliest, 1000);
    return visible.map((task, index) => ({
      task,
      left: ((starts[index] - earliest) / span) * 100,
      width: Math.max((Math.max(task.executionTime, 100) / span) * 100, 4),
    }));
  }, [tasks]);

  async function createTask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      await submitTask({ name, priority, executionTime, schedulingAlgorithm: algorithm });
      setName("");
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Task submission failed.");
    } finally {
      setBusy(false);
    }
  }

  async function enqueue(taskId: string) {
    setBusy(true);
    setError("");
    try {
      await queueTask(taskId);
      await refresh();
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Queue request failed.");
    } finally {
      setBusy(false);
    }
  }

  async function compareAlgorithms() {
    setBusy(true);
    setError("");
    try {
      setBenchmark(await runBenchmark());
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Benchmark failed.");
    } finally {
      setBusy(false);
    }
  }

  const canOperate = role.includes("OPERATOR") || role.includes("ADMIN");

  return (
    <main className="min-h-screen px-4 py-7 text-slate-100 sm:px-7 lg:px-10">
      <div className="mx-auto max-w-7xl">
        <header className="flex flex-wrap items-center justify-between gap-4 border-b border-slate-800 pb-6">
          <div>
            <p className="text-xs font-bold uppercase tracking-[0.3em] text-cyan-400">FORGE / Runtime Grid</p>
            <h1 className="mt-2 text-2xl font-semibold text-white">Systems control plane</h1>
          </div>
          <div className="flex items-center gap-3">
            <span className="rounded-full border border-slate-700 px-3 py-1.5 text-xs text-slate-300">{role}</span>
            <button className="rounded-lg border border-slate-700 px-3 py-2 text-sm text-slate-300 hover:border-slate-500" onClick={onLogout}>
              Sign out
            </button>
          </div>
        </header>

        {error && <p className="mt-5 rounded-lg border border-rose-900 bg-rose-950/50 px-4 py-3 text-sm text-rose-200" role="alert">{error}</p>}

        <section aria-label="Scheduler metrics" className="mt-7 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard label="Queue backlog" value={metrics.queueLength} detail="tasks waiting" />
          <MetricCard label="Completed tasks" value={metrics.completedTasks} detail={`${metrics.completedTasksPerSecond.toFixed(2)} tasks / sec`} />
          <MetricCard label="Average wait" value={`${metrics.averageWaitingTimeMs.toFixed(1)} ms`} detail="completed executions" />
          <MetricCard label="Worker utilization" value={`${metrics.workerUtilizationPercent.toFixed(1)}%`} detail={`${metrics.busyWorkers} / ${metrics.totalWorkers} workers busy`} />
        </section>

        <section className="mt-7 grid gap-6 xl:grid-cols-[minmax(0,1.35fr)_minmax(320px,0.65fr)]">
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
            <div className="flex items-center justify-between gap-4">
              <div>
                <h2 className="font-semibold text-white">Task execution</h2>
                <p className="mt-1 text-xs text-slate-500">Refreshes every five seconds</p>
              </div>
              <button className="text-sm text-cyan-300 hover:text-cyan-200" onClick={() => void refresh()}>Refresh</button>
            </div>
            {canOperate && (
              <form className="mt-5 grid gap-3 rounded-lg bg-slate-950/70 p-4 sm:grid-cols-2 lg:grid-cols-5" onSubmit={createTask}>
                <input aria-label="Task name" className="rounded-md border border-slate-700 bg-slate-900 px-3 py-2 text-sm sm:col-span-2 lg:col-span-1" onChange={(event) => setName(event.target.value)} placeholder="Task name" required value={name} />
                <input aria-label="Priority" className="rounded-md border border-slate-700 bg-slate-900 px-3 py-2 text-sm" max={10} min={1} onChange={(event) => setPriority(Number(event.target.value))} type="number" value={priority} />
                <input aria-label="Execution time in ms" className="rounded-md border border-slate-700 bg-slate-900 px-3 py-2 text-sm" min={1} onChange={(event) => setExecutionTime(Number(event.target.value))} type="number" value={executionTime} />
                <select aria-label="Scheduling algorithm" className="rounded-md border border-slate-700 bg-slate-900 px-3 py-2 text-sm" onChange={(event) => setAlgorithm(event.target.value)} value={algorithm}>
                  {["FCFS", "SJF", "PRIORITY", "ROUND_ROBIN", "SRTF", "MULTILEVEL_QUEUE", "MULTILEVEL_FEEDBACK_QUEUE", "ADAPTIVE"].map((item) => <option key={item}>{item}</option>)}
                </select>
                <button className="rounded-md bg-cyan-400 px-3 py-2 text-sm font-semibold text-slate-950 disabled:opacity-50" disabled={busy} type="submit">Submit task</button>
              </form>
            )}
            <div className="mt-4 divide-y divide-slate-800">
              {tasks.length === 0 ? (
                <p className="py-8 text-center text-sm text-slate-500">No tasks returned by the backend.</p>
              ) : tasks.map((task) => (
                <div className="flex flex-wrap items-center justify-between gap-3 py-3" key={task.id}>
                  <button className="min-w-0 flex-1 text-left" onClick={() => setSelectedTaskId(task.id)}>
                    <span className="block truncate text-sm font-medium text-slate-200">{task.name}</span>
                    <span className="mt-1 block text-xs text-slate-500">{task.schedulingAlgorithm} · priority {task.priority} · {task.executionTime} ms</span>
                  </button>
                  <span className={`rounded-full border px-2.5 py-1 text-[11px] font-semibold ${statusColor[task.status]}`}>{task.status}</span>
                  {canOperate && task.status === "CREATED" && (
                    <button className="rounded-md border border-slate-700 px-2.5 py-1.5 text-xs text-cyan-300 disabled:opacity-50" disabled={busy} onClick={() => void enqueue(task.id)}>Queue</button>
                  )}
                </div>
              ))}
            </div>
          </div>

          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
            <h2 className="font-semibold text-white">Worker nodes</h2>
            <p className="mt-1 text-xs text-slate-500">Heartbeat and scheduler availability</p>
            <div className="mt-5 space-y-3">
              {workers.length === 0 ? <p className="text-sm text-slate-500">No workers returned.</p> : workers.map((worker) => (
                <div className="flex items-center justify-between rounded-lg bg-slate-950/70 px-3 py-3" key={worker.id}>
                  <div>
                    <p className="text-sm text-slate-200">{worker.name}</p>
                    <p className="mt-1 text-xs text-slate-500">{worker.lastHeartbeatAt ? new Date(worker.lastHeartbeatAt).toLocaleTimeString() : "No heartbeat"}</p>
                  </div>
                  <span className={`rounded-full px-2.5 py-1 text-xs ${worker.status === "IDLE" ? "bg-emerald-950 text-emerald-300" : worker.status === "BUSY" ? "bg-cyan-950 text-cyan-300" : "bg-rose-950 text-rose-300"}`}>{worker.status}</span>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section className="mt-6 rounded-xl border border-slate-800 bg-slate-900/70 p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="font-semibold text-white">Execution timeline</h2>
              <p className="mt-1 text-xs text-slate-500">Select a task row to inspect its planned execution span.</p>
            </div>
            {selectedTask && <span className="text-xs text-cyan-300">{selectedTask.name} · {selectedTask.status}</span>}
          </div>
          <div className="mt-5 space-y-3">
            {timeline.map(({ task, left, width }) => (
              <button aria-label={`Select ${task.name} on timeline`} className="grid w-full grid-cols-[7rem_1fr] items-center gap-3 text-left" key={task.id} onClick={() => setSelectedTaskId(task.id)}>
                <span className="truncate text-xs text-slate-400">{task.name}</span>
                <span className="relative h-6 rounded bg-slate-950">
                  <span className="absolute top-1 h-4 rounded bg-cyan-500/80" style={{ left: `${left}%`, width: `${width}%` }} />
                </span>
              </button>
            ))}
            {timeline.length === 0 && <p className="text-sm text-slate-500">Task timeline will appear when tasks are available.</p>}
          </div>
        </section>

        <section className="mt-6 rounded-xl border border-slate-800 bg-slate-900/70 p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 className="font-semibold text-white">Scheduling comparison</h2>
              <p className="mt-1 text-xs text-slate-500">Deterministic synthetic workload; bars compare mean turnaround.</p>
            </div>
            <button className="rounded-lg border border-cyan-800 px-3 py-2 text-sm text-cyan-300 hover:bg-cyan-950/50 disabled:opacity-50" disabled={busy} onClick={() => void compareAlgorithms()}>
              {busy ? "Working…" : "Run benchmark"}
            </button>
          </div>
          {benchmark && <div className="mt-5 space-y-3">
            {benchmark.results.map((result) => {
              const max = Math.max(...benchmark.results.map((item) => item.averageTurnaroundTimeMs), 1);
              return (
                <div className="grid grid-cols-[7rem_1fr_5rem] items-center gap-3" key={result.algorithm}>
                  <span className="text-xs text-slate-400">{result.algorithm}</span>
                  <span className="h-2 rounded bg-slate-950">
                    <span className="block h-2 rounded bg-cyan-500" style={{ width: `${(result.averageTurnaroundTimeMs / max) * 100}%` }} />
                  </span>
                  <span className="text-right text-xs tabular-nums text-slate-400">{result.averageTurnaroundTimeMs.toFixed(0)} ms</span>
                </div>
              );
            })}
          </div>}
        </section>

        <section className="mt-6 grid gap-6 xl:grid-cols-2">
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
            <h2 className="font-semibold text-white">Security alerts</h2>
            <p className="mt-1 text-xs text-slate-500">Threat analysis from the security service</p>
            <div className="mt-4 space-y-3">
              {securityAlerts.length === 0 ? <p className="text-sm text-slate-500">No active alerts.</p> : securityAlerts.slice(0, 8).map((alert) => (
                <article className="rounded-lg bg-slate-950/70 p-3" key={alert.eventId}>
                  <div className="flex items-center justify-between gap-3">
                    <span className="text-sm font-medium text-slate-200">{alert.eventType}</span>
                    <span className="rounded-full bg-rose-950 px-2 py-1 text-[11px] text-rose-300">{alert.severity}</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-500">{alert.actor} · {alert.resource} · {new Date(alert.createdAt).toLocaleString()}</p>
                  <p className="mt-2 text-xs text-rose-200">{alert.reasons.join(" · ")}</p>
                </article>
              ))}
            </div>
          </div>

          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-5">
            <h2 className="font-semibold text-white">Audit log</h2>
            <p className="mt-1 text-xs text-slate-500">Latest authenticated service events</p>
            <div className="mt-4 space-y-2">
              {auditLogs.length === 0 ? <p className="text-sm text-slate-500">No audit entries returned.</p> : auditLogs.slice(0, 8).map((entry) => (
                <div className="flex items-center justify-between gap-3 rounded-lg bg-slate-950/70 px-3 py-2" key={entry.logId}>
                  <div>
                    <p className="text-sm text-slate-200">{entry.action}</p>
                    <p className="mt-1 text-xs text-slate-500">{entry.actor} · {entry.eventId}</p>
                  </div>
                  <time className="shrink-0 text-xs text-slate-500">{new Date(entry.createdAt).toLocaleTimeString()}</time>
                </div>
              ))}
            </div>
          </div>
        </section>

        <section aria-label="Database telemetry" className="mt-6 rounded-xl border border-slate-800 bg-slate-900/70 p-5">
          <h2 className="font-semibold text-white">Database internals</h2>
          <p className="mt-1 text-xs text-slate-500">Custom task index, LRU buffer pool, query and transaction telemetry</p>
          {databaseMetrics ? (
            <div className="mt-4 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
              <MetricCard label="Buffer hit rate" value={`${(databaseMetrics.bufferPool.hitRatio * 100).toFixed(1)}%`} detail={`${databaseMetrics.bufferPool.hits} hits · ${databaseMetrics.bufferPool.misses} misses`} />
              <MetricCard label="Resident pages" value={`${databaseMetrics.bufferPool.residentPages} / ${databaseMetrics.bufferPool.capacity}`} detail={`${databaseMetrics.bufferPool.evictions} LRU evictions`} />
              <MetricCard label="Query latency" value={`${databaseMetrics.queries.averageLatencyMs.toFixed(2)} ms`} detail={`${databaseMetrics.queries.queryCount} queries · ${databaseMetrics.queries.queryFailures} failures`} />
              <MetricCard label="Transactions" value={databaseMetrics.transactions.count} detail={`${databaseMetrics.transactions.failures} failures · ${databaseMetrics.indexedTaskCount} indexed tasks`} />
            </div>
          ) : <p className="mt-4 text-sm text-slate-500">Database telemetry unavailable.</p>}
        </section>
      </div>
    </main>
  );
}

function MetricCard({ label, value, detail }: { label: string; value: string | number; detail: string }) {
  return (
    <article className="rounded-xl border border-slate-800 bg-slate-900/70 p-4">
      <p className="text-xs font-medium uppercase tracking-wide text-slate-500">{label}</p>
      <p className="mt-3 text-2xl font-semibold text-white">{value}</p>
      <p className="mt-1 text-xs text-slate-500">{detail}</p>
    </article>
  );
}
