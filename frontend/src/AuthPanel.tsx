import { useState } from "react";
import type { FormEvent } from "react";
import { authenticate } from "./api";
import type { AuthTokens } from "./api";

type AuthPanelProps = {
  onAuthenticated: (tokens: AuthTokens) => void;
};

export default function AuthPanel({ onAuthenticated }: AuthPanelProps) {
  const [mode, setMode] = useState<"login" | "register">("login");
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setBusy(true);
    setError("");
    try {
      const tokens = await authenticate(mode, {
        username,
        ...(mode === "register" ? { email } : {}),
        password,
      });
      onAuthenticated(tokens);
    } catch (requestError) {
      setError(requestError instanceof Error ? requestError.message : "Sign-in failed.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="grid min-h-screen place-items-center px-5 py-12">
      <section className="w-full max-w-md rounded-2xl border border-slate-800 bg-slate-900/80 p-8 shadow-2xl shadow-cyan-950/20">
        <p className="text-xs font-bold uppercase tracking-[0.3em] text-cyan-400">
          FORGE / Runtime Grid
        </p>
        <h1 className="mt-5 text-3xl font-semibold text-white">
          {mode === "login" ? "Welcome back" : "Create your account"}
        </h1>
        <p className="mt-2 text-sm text-slate-400">
          Sign in to inspect the scheduler and manage task execution.
        </p>
        <div className="mt-6 grid grid-cols-2 rounded-lg bg-slate-950 p-1">
          {(["login", "register"] as const).map((option) => (
            <button
              aria-pressed={mode === option}
              className={`rounded-md px-3 py-2 text-sm capitalize ${
                mode === option ? "bg-slate-700 text-white" : "text-slate-400"
              }`}
              key={option}
              onClick={() => {
                setMode(option);
                setError("");
              }}
              type="button"
            >
              {option}
            </button>
          ))}
        </div>
        <form className="mt-6 space-y-4" onSubmit={submit}>
          <label className="block text-sm text-slate-300">
            Username
            <input
              autoComplete="username"
              className="mt-2 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-white outline-none focus:border-cyan-500"
              onChange={(event) => setUsername(event.target.value)}
              required
              value={username}
            />
          </label>
          {mode === "register" && (
            <label className="block text-sm text-slate-300">
              Email
              <input
                autoComplete="email"
                className="mt-2 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-white outline-none focus:border-cyan-500"
                onChange={(event) => setEmail(event.target.value)}
                required
                type="email"
                value={email}
              />
            </label>
          )}
          <label className="block text-sm text-slate-300">
            Password
            <input
              autoComplete={mode === "login" ? "current-password" : "new-password"}
              className="mt-2 w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2.5 text-white outline-none focus:border-cyan-500"
              onChange={(event) => setPassword(event.target.value)}
              required
              type="password"
              value={password}
            />
          </label>
          {error && <p className="text-sm text-rose-300" role="alert">{error}</p>}
          <button
            className="w-full rounded-lg bg-cyan-400 px-4 py-3 font-semibold text-slate-950 transition hover:bg-cyan-300 disabled:opacity-50"
            disabled={busy}
            type="submit"
          >
            {busy ? "Connecting…" : mode === "login" ? "Sign in" : "Register"}
          </button>
        </form>
      </section>
    </main>
  );
}
