import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import {
  BasketLine,
  Checkout,
  CounterBranch,
  CounterContext,
  CounterMenu,
  Modality,
  Quote,
  Receipt,
} from "./types";

export const counterApi = {
  async product(branch: string, id: string, modality: Modality) {
    return (
      await client.get<import("./types").MenuProduct>(
        `/api/v1/counter/${branch}/products/${id}`,
        { params: { modality } },
      )
    ).data;
  },
  async branches() {
    return (await client.get<CounterBranch[]>("/api/v1/counter/branches")).data;
  },
  async context(branch: string) {
    return (await client.get<CounterContext>(`/api/v1/counter/${branch}`)).data;
  },
  async menu(
    branch: string,
    q: string,
    category: string,
    modality: Modality,
    page: number,
  ) {
    return (
      await client.get<CounterMenu>(`/api/v1/counter/${branch}/menu`, {
        params: { q, category, modality, page },
      })
    ).data;
  },
  async open(branch: string, operationId: string, opening: string) {
    return (
      await client.post(
        `/api/v1/counter/${branch}/open`,
        { operationId, opening },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
  async quote(branchId: string, modality: Modality, lines: BasketLine[]) {
    return (
      await client.post<Quote>(
        "/api/v1/counter/quote",
        {
          branchId,
          modality,
          lines: lines.map((l) => ({
            productId: l.product.id,
            quantity: l.count,
            lineId: l.lineId,
            optionIds: l.optionIds ?? [],
            chosenPrice: l.product.price,
            pricingRevision: l.product.pricing?.revision,
            optionRevision: l.product.choices?.revision,
          })),
        },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
  async checkout(body: Checkout) {
    return (
      await client.post<Receipt>("/api/v1/counter/checkout", body, {
        headers: await csrfHeaders(),
      })
    ).data;
  },
  async operation(id: string) {
    return (await client.get<Receipt>(`/api/v1/counter/operations/${id}`)).data;
  },
  async print(id: string, requestId: string) {
    return (
      await client.post<Receipt>(
        `/api/v1/counter/operations/${id}/print`,
        { requestId },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
};

const PENDING = "spiedo:mostrador:pendiente";
export function rememberPending(value: Checkout | null) {
  try {
    if (value) sessionStorage.setItem(PENDING, JSON.stringify(value));
    else sessionStorage.removeItem(PENDING);
    return true;
  } catch {
    return false;
  }
}
export function rememberTicket(id: string) {
  try {
    sessionStorage.setItem("spiedo:mostrador:ultimo-ticket", id);
  } catch {
    /* La venta ya está confirmada en el servidor. */
  }
}
export function lastTicket() {
  try {
    return sessionStorage.getItem("spiedo:mostrador:ultimo-ticket");
  } catch {
    return null;
  }
}
export function readPending(): Checkout | null {
  try {
    const raw = sessionStorage.getItem(PENDING);
    if (!raw) return null;
    const value = JSON.parse(raw) as Checkout;
    if (
      !value ||
      typeof value.operationId !== "string" ||
      !Array.isArray(value.lines) ||
      typeof value.branchId !== "string"
    )
      return null;
    return value;
  } catch {
    return null;
  }
}
