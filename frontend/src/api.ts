declare global {
  interface ImportMeta {
    readonly env: {
      readonly VITE_API_BASE_URL?: string;
    };
  }
}

export type AuthTokens = {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  role: string;
};

export type ForgeTask = {
  id: string;
  name: string;
  priority: number;
  executionTime: number;
  status: "CREATED" | "QUEUED" | "RUNNING" | "COMPLETED" | "FAILED" | "CANCELLED";
  schedulingAlgorithm: string;
  arrivalTime: string;
  createdAt: string;
  updatedAt: string;
};

export type ForgeWorker = {
  id: string;
  name: string;
  status: "IDLE" | "BUSY" | "OFFLINE";
  lastHeartbeatAt: string | null;
};

export type SchedulerMetrics = {
  queueLength: number;
  completedTasks: number;
  completedTasksPerSecond: number;
  averageWaitingTimeMs: number;
  averageTurnaroundTimeMs: number;
  busyWorkers: number;
  totalWorkers: number;
  workerUtilizationPercent: number;
};

export type BenchmarkResult = {
  algorithm: string;
  selectedAdaptiveAlgorithm: string | null;
  averageWaitingTimeMs: number;
  averageTurnaroundTimeMs: number;
  averageResponseTimeMs: number;
  throughputTasksPerSecond: number;
  workerUtilizationPercent: number;
  totalExecutionTimeMs: number;
};

export type BenchmarkResponse = {
  seed: number;
  taskCount: number;
  results: BenchmarkResult[];
};

export type DatabaseMetrics = {
  queries: {
    queryCount: number;
    queryFailures: number;
    averageLatencyMs: number;
    maxLatencyMs: number;
  };
  bufferPool: {
    capacity: number;
    residentPages: number;
    hits: number;
    misses: number;
    evictions: number;
    hitRatio: number;
  };
  indexedTaskCount: number;
  transactions: {
    count: number;
    failures: number;
    averageDurationMs: number;
    maxDurationMs: number;
  };
};

export type SecurityAlert = {
  eventId: string;
  eventType: string;
  actor: string;
  sourceIp: string;
  resource: string;
  severity: string;
  reasons: string[];
  details: Record<string, unknown>;
  createdAt: string;
};

export type SecurityAuditLog = {
  logId: string;
  eventId: string;
  action: string;
  actor: string;
  details: Record<string, unknown>;
  createdAt: string;
};

const API_BASE = import.meta.env.VITE_API_BASE_URL ?? "";
const ACCESS_TOKEN_KEY = "forge.accessToken";
const REFRESH_TOKEN_KEY = "forge.refreshToken";
const ROLE_KEY = "forge.role";

let refreshInProgress: Promise<boolean> | null = null;

export function getStoredTokens(): AuthTokens | null {
  const accessToken = localStorage.getItem(ACCESS_TOKEN_KEY);
  const refreshToken = localStorage.getItem(REFRESH_TOKEN_KEY);
  if (!accessToken || !refreshToken) return null;
  return {
    accessToken,
    refreshToken,
    tokenType: "Bearer",
    role: localStorage.getItem(ROLE_KEY) ?? "",
  };
}

export function storeTokens(tokens: AuthTokens): void {
  localStorage.setItem(ACCESS_TOKEN_KEY, tokens.accessToken);
  localStorage.setItem(REFRESH_TOKEN_KEY, tokens.refreshToken);
  localStorage.setItem(ROLE_KEY, tokens.role);
}

export function clearStoredTokens(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY);
  localStorage.removeItem(REFRESH_TOKEN_KEY);
  localStorage.removeItem(ROLE_KEY);
}

async function refreshAccessToken(): Promise<boolean> {
  if (refreshInProgress) return refreshInProgress;
  const current = getStoredTokens();
  if (!current) return false;

  refreshInProgress = (async () => {
    const response = await fetch(`${API_BASE}/api/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refreshToken: current.refreshToken }),
    });
    if (!response.ok) {
      clearStoredTokens();
      return false;
    }
    const renewed = (await response.json()) as AuthTokens;
    storeTokens(renewed);
    return true;
  })();

  try {
    return await refreshInProgress;
  } finally {
    refreshInProgress = null;
  }
}

async function request<T>(
  path: string,
  options: RequestInit = {},
  retryAfterRefresh = true,
): Promise<T> {
  const headers = new Headers(options.headers);
  const tokens = getStoredTokens();
  if (tokens) headers.set("Authorization", `Bearer ${tokens.accessToken}`);
  if (options.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }

  const response = await fetch(`${API_BASE}${path}`, { ...options, headers });
  if (
    response.status === 401 &&
    retryAfterRefresh &&
    !path.startsWith("/api/auth/") &&
    (await refreshAccessToken())
  ) {
    return request<T>(path, options, false);
  }
  if (!response.ok) {
    const payload: unknown = await response.json().catch(() => null);
    const message =
      typeof payload === "object" &&
      payload !== null &&
      "error" in payload &&
      typeof payload.error === "string"
        ? payload.error
        : `Request failed (${response.status})`;
    throw new Error(message);
  }
  return (await response.json()) as T;
}

export async function authenticate(
  mode: "login" | "register",
  values: { username: string; email?: string; password: string },
): Promise<AuthTokens> {
  const tokens = await request<AuthTokens>(`/api/auth/${mode}`, {
    method: "POST",
    body: JSON.stringify(values),
  });
  storeTokens(tokens);
  return tokens;
}

export function getTasks(): Promise<ForgeTask[]> {
  return request("/api/tasks");
}

export function getWorkers(): Promise<ForgeWorker[]> {
  return request("/api/workers");
}

export function getSchedulerMetrics(): Promise<SchedulerMetrics> {
  return request("/api/metrics/scheduler");
}

export function getDatabaseMetrics(): Promise<DatabaseMetrics> {
  return request("/api/metrics/database");
}

export function getSecurityAlerts(): Promise<SecurityAlert[]> {
  return request("/api/security/alerts");
}

export function getSecurityAuditLogs(): Promise<SecurityAuditLog[]> {
  return request("/api/security/audit");
}

export function submitTask(input: {
  name: string;
  priority: number;
  executionTime: number;
  schedulingAlgorithm: string;
}): Promise<ForgeTask> {
  return request("/api/tasks", {
    method: "POST",
    body: JSON.stringify({
      ...input,
      description: "Submitted from the FORGE dashboard",
      payload: "{}",
    }),
  });
}

export function queueTask(taskId: string): Promise<ForgeTask> {
  return request(`/api/tasks/${taskId}/queue`, { method: "POST" });
}

export function runBenchmark(): Promise<BenchmarkResponse> {
  return request("/api/benchmarks/run", {
    method: "POST",
    body: JSON.stringify({
      taskCount: 8,
      minExecutionTimeMs: 20,
      maxExecutionTimeMs: 250,
      seed: Date.now(),
    }),
  });
}
