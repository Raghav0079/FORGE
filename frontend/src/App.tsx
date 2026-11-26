import { useState } from "react";
import AuthPanel from "./AuthPanel";
import Dashboard from "./Dashboard";
import { clearStoredTokens, getStoredTokens } from "./api";
import type { AuthTokens } from "./api";

export default function App() {
  const [tokens, setTokens] = useState<AuthTokens | null>(getStoredTokens);

  function signOut() {
    clearStoredTokens();
    setTokens(null);
  }

  return tokens ? (
    <Dashboard role={tokens.role} onLogout={signOut} />
  ) : (
    <AuthPanel onAuthenticated={setTokens} />
  );
}
