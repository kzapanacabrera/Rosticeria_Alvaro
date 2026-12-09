import client from "../../../api/client";
import { csrfHeaders } from "../../../api/csrf";
import { ManagedUser, UserOptions, UserPage, UserProfile } from "./types";
const base = "/api/v1/admin/users";
export const usersApi = {
  remove: async (id: string, revision: string) => {
    await client.delete(`${base}/${id}`, {
      params: { revision },
      headers: await csrfHeaders(),
    });
  },
  options: async () => (await client.get<UserOptions>(`${base}/options`)).data,
  list: async (q = "", page = 0, includeInactive = false) =>
    (
      await client.get<UserPage>(base, {
        params: { q, page, size: 20, includeInactive },
      })
    ).data,
  get: async (id: string) =>
    (await client.get<ManagedUser>(`${base}/${id}`)).data,
  create: async (profile: UserProfile, password: string) =>
    (
      await client.post<ManagedUser>(
        base,
        { profile, password },
        { headers: await csrfHeaders() },
      )
    ).data,
  update: async (id: string, profile: UserProfile) =>
    (
      await client.put<ManagedUser>(`${base}/${id}`, profile, {
        headers: await csrfHeaders(),
      })
    ).data,
  password: async (
    id: string,
    revision: string,
    password: string,
    currentPassword: string,
  ) =>
    (
      await client.post<ManagedUser>(
        `${base}/${id}/password`,
        { revision, password, currentPassword },
        { headers: await csrfHeaders() },
      )
    ).data,
};
