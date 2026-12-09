import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { PurchaseInput, PurchaseReceipt } from "./types";
export const path = (branch: string) => `/api/v1/purchasing/${branch}`;
export const purchaseApi = {
  receive: async (branch: string, input: PurchaseInput) =>
    (
      await client.post<PurchaseReceipt>(path(branch), input, {
        headers: await csrfHeaders(),
      })
    ).data,
  operation: async (branch: string, key: string) =>
    (await client.get<PurchaseReceipt>(`${path(branch)}/operations/${key}`))
      .data,
};
