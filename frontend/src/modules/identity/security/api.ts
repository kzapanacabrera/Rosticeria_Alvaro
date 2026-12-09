import client from "../../../api/client";
import { csrfHeaders } from "../../../api/csrf";

export interface SecurityProfile {
  username: string;
  fullName: string;
  email: string | null;
  verifiedAt: string | null;
  mailReady: boolean;
  suggestedEmail: string;
}
export interface Requested {
  requestId: string;
  message: string;
  expiresInSeconds: number;
}
export const accountApi = {
  async profile() {
    return (await client.get<SecurityProfile>("/api/v1/account/security")).data;
  },
  async password(currentPassword: string, password: string) {
    await client.post(
      "/api/v1/account/password",
      { currentPassword, password },
      { headers: await csrfHeaders() },
    );
  },
  async verifyRequest(
    requestId: string,
    email: string,
    currentPassword: string,
  ) {
    return (
      await client.post<Requested>(
        "/api/v1/account/email/request",
        { requestId, email, currentPassword },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
  async verify(requestId: string, code: string) {
    await client.post(
      "/api/v1/account/email/confirm",
      { requestId, code },
      { headers: await csrfHeaders() },
    );
  },
  async status() {
    return (
      await client.get<{ enabled: boolean }>("/api/v1/auth/recovery/status")
    ).data;
  },
  async request(requestId: string, username: string, email: string) {
    return (
      await client.post<Requested>(
        "/api/v1/auth/recovery/request",
        { requestId, username, email },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
  async reset(requestId: string, code: string, password: string) {
    await client.post(
      "/api/v1/auth/recovery/reset",
      { requestId, code, password },
      { headers: await csrfHeaders() },
    );
  },
};
