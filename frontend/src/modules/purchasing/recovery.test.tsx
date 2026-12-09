import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { NewPurchasePage } from "./NewPurchasePage";
import { purchaseApi } from "./api";
import { ApiError } from "../../api/client";

vi.mock("./PurchaseLayout", () => ({
  usePurchaseScope: () => ({
    branch: "9007199254740993",
    user: "9007199254740994",
  }),
}));
vi.mock("./api", () => ({
  purchaseApi: { operation: vi.fn(), receive: vi.fn() },
}));
vi.mock("../../api/client", async (original) => {
  const actual = await original<typeof import("../../api/client")>();
  return {
    ...actual,
    default: { get: vi.fn(async () => ({ data: { items: [] } })) },
  };
});
const storage = "spiedo:compra:9007199254740994:9007199254740993";
const key = "f0f59221-1ec6-4a47-8c61-040c655c45f1";
beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  sessionStorage.setItem(storage, key);
});
function page() {
  render(
    <MemoryRouter initialEntries={["/compras/nueva"]}>
      <Routes>
        <Route path="/compras/nueva" element={<NewPurchasePage />} />
        <Route
          path="/compras/:id"
          element={<h1>Compra confirmada en servidor</h1>}
        />
      </Routes>
    </MemoryRouter>,
  );
}
describe("Recuperar una compra después de recargar", () => {
  it("exige comprobar el identificador pendiente antes de preparar otro contenido", async () => {
    vi.mocked(purchaseApi.operation).mockRejectedValue(
      new ApiError({
        title: "No existe",
        status: 404,
        detail: "No existe",
        instance: "",
        timestamp: "",
      }),
    );
    page();
    const select = await screen.findByLabelText(
      "Número del comprobante (opcional)",
    );
    expect(select).toBeDisabled();
    await userEvent
      .setup()
      .click(screen.getByRole("button", { name: "Comprobar compra" }));
    await waitFor(() => expect(select).toBeEnabled());
    expect(purchaseApi.operation).toHaveBeenCalledWith("9007199254740993", key);
    expect(sessionStorage.getItem(storage)).toBe(key);
    expect(purchaseApi.receive).not.toHaveBeenCalled();
  });
  it("recupera el documento confirmado y limpia el pendiente sin emitir otra compra", async () => {
    vi.mocked(purchaseApi.operation).mockResolvedValue({
      id: "9007199254740995",
      branchId: "9007199254740993",
      document: "PRUEBA",
      date: "2026-11-08",
      receivedAt: "2026-11-08T12:00:00Z",
      notes: null,
      total: "120.00",
      lines: [],
    });
    page();
    await screen.findByLabelText("Número del comprobante (opcional)");
    await userEvent
      .setup()
      .click(screen.getByRole("button", { name: "Comprobar compra" }));
    expect(
      await screen.findByRole("heading", {
        name: "Compra confirmada en servidor",
      }),
    ).toBeVisible();
    expect(sessionStorage.getItem(storage)).toBeNull();
    expect(purchaseApi.receive).not.toHaveBeenCalled();
  });
});
