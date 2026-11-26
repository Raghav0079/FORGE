import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { clearStoredTokens, getTasks, storeTokens } from "./api";

describe("API client", () => {
  const fetchMock = vi.fn();

  beforeEach(() => {
    clearStoredTokens();
    fetchMock.mockReset();
    fetchMock.mockResolvedValue(
      new Response("[]", { status: 200, headers: { "Content-Type": "application/json" } }),
    );
    vi.stubGlobal("fetch", fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    clearStoredTokens();
  });

  it("attaches the stored access token to API requests", async () => {
    storeTokens({
      accessToken: "signed-access-token",
      refreshToken: "refresh-token",
      tokenType: "Bearer",
      role: "ROLE_OPERATOR",
    });

    await expect(getTasks()).resolves.toEqual([]);

    const [, options] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(new Headers(options.headers).get("Authorization")).toBe(
      "Bearer signed-access-token",
    );
  });
});
