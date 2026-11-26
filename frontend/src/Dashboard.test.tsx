import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Dashboard from "./Dashboard";
import {
  getDatabaseMetrics,
  getSchedulerMetrics,
  getSecurityAlerts,
  getSecurityAuditLogs,
  getTasks,
  getWorkers,
} from "./api";

vi.mock("./api", () => ({
  getDatabaseMetrics: vi.fn(),
  getSchedulerMetrics: vi.fn(),
  getSecurityAlerts: vi.fn(),
  getSecurityAuditLogs: vi.fn(),
  getTasks: vi.fn(),
  getWorkers: vi.fn(),
  queueTask: vi.fn(),
  runBenchmark: vi.fn(),
  submitTask: vi.fn(),
}));

describe("Dashboard", () => {
  beforeEach(() => {
    vi.mocked(getTasks).mockResolvedValue([]);
    vi.mocked(getWorkers).mockResolvedValue([]);
    vi.mocked(getSchedulerMetrics).mockResolvedValue({
      queueLength: 0,
      completedTasks: 0,
      completedTasksPerSecond: 0,
      averageWaitingTimeMs: 0,
      averageTurnaroundTimeMs: 0,
      busyWorkers: 0,
      totalWorkers: 0,
      workerUtilizationPercent: 0,
    });
    vi.mocked(getDatabaseMetrics).mockResolvedValue({
      queries: { queryCount: 6, queryFailures: 0, averageLatencyMs: 1.5, maxLatencyMs: 3 },
      bufferPool: { capacity: 256, residentPages: 4, hits: 3, misses: 1, evictions: 0, hitRatio: 0.75 },
      indexedTaskCount: 4,
      transactions: { count: 8, failures: 0, averageDurationMs: 2, maxDurationMs: 4 },
    });
    vi.mocked(getSecurityAlerts).mockResolvedValue([{
      eventId: "alert-1",
      eventType: "LOGIN_FAILURE",
      actor: "operator",
      sourceIp: "192.0.2.1",
      resource: "/api/auth/login",
      severity: "HIGH",
      reasons: ["Brute-force login burst"],
      details: {},
      createdAt: "2026-01-01T10:00:00Z",
    }]);
    vi.mocked(getSecurityAuditLogs).mockResolvedValue([{
      logId: "audit-1",
      eventId: "event-1",
      action: "TASK_SUBMITTED",
      actor: "operator",
      details: {},
      createdAt: "2026-01-01T10:00:00Z",
    }]);
  });

  it("shows security feeds, database telemetry, and advanced scheduling options", async () => {
    render(<Dashboard role="ROLE_ADMIN" onLogout={vi.fn()} />);

    expect(await screen.findByText("Brute-force login burst")).toBeInTheDocument();
    expect(screen.getByText("TASK_SUBMITTED")).toBeInTheDocument();
    expect(screen.getByLabelText("Database telemetry")).toBeInTheDocument();
    expect(screen.getByText("75.0%")).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "SRTF" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "MULTILEVEL_QUEUE" })).toBeInTheDocument();
    expect(screen.getByRole("option", { name: "MULTILEVEL_FEEDBACK_QUEUE" })).toBeInTheDocument();
  });
});
