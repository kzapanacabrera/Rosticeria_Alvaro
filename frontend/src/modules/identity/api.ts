import client from "../../api/client";
import { Session, Workspace } from "./types";

async function csrf() {
  const { data } = await client.get<{ token: string; headerName: string }>(
    "/api/v1/auth/csrf",
  );
  client.defaults.headers.common[data.headerName] = data.token;
}
export const identityApi = {
  async me(): Promise<Session> {
    return (await client.get<Session>("/api/v1/auth/me")).data;
  },
  async login(username: string, password: string): Promise<Session> {
    await csrf();
    const { data } = await client.post<Session>(
      "/api/v1/auth/login",
      new URLSearchParams({ username: username.trim(), password }),
      { headers: { "Content-Type": "application/x-www-form-urlencoded" } },
    );
    await csrf();
    return data;
  },
  async selectBranch(branchId: string): Promise<Session> {
    await csrf();
    return (await client.post<Session>("/api/v1/auth/branch", { branchId }))
      .data;
  },
  async logout(): Promise<void> {
    await csrf();
    await client.post("/api/v1/auth/logout");
  },
  async workspace(): Promise<Workspace> {
    return (await client.get<Workspace>("/api/v1/workspace")).data;
  },
};
