import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AuthPanel from "./AuthPanel";
import { authenticate } from "./api";

vi.mock("./api", () => ({
  authenticate: vi.fn(),
}));

describe("AuthPanel", () => {
  beforeEach(() => {
    vi.mocked(authenticate).mockReset();
  });

  it("submits credentials and hands the returned tokens to the app", async () => {
    const tokens = {
      accessToken: "access",
      refreshToken: "refresh",
      tokenType: "Bearer",
      role: "ROLE_OPERATOR",
    };
    const onAuthenticated = vi.fn();
    vi.mocked(authenticate).mockResolvedValue(tokens);
    render(<AuthPanel onAuthenticated={onAuthenticated} />);

    fireEvent.change(screen.getByLabelText("Username"), { target: { value: "operator" } });
    fireEvent.change(screen.getByLabelText("Password"), { target: { value: "secret" } });
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

    await waitFor(() => expect(onAuthenticated).toHaveBeenCalledWith(tokens));
    expect(authenticate).toHaveBeenCalledWith("login", {
      username: "operator",
      password: "secret",
    });
  });

  it("reveals the email field for registration", () => {
    render(<AuthPanel onAuthenticated={vi.fn()} />);
    fireEvent.click(screen.getByRole("button", { name: "register" }));
    expect(screen.getByLabelText("Email")).toBeInTheDocument();
  });
});
