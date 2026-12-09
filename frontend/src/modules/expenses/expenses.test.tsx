import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { ExpensesPage } from "./ExpensesPage";
import { expenseApi, Expense } from "./api";
import { ApiError } from "../../api/client";
import { businessToday } from "../../shared/periods";
const auth = vi.hoisted(() => ({
  session: {
    user: { id: "9007199254740993", fullName: "Dueña" },
    activeBranch: {
      id: "9007199254740994",
      name: "Central",
      permissions: [
        "VER_MARGENES_UTILIDAD",
        "VER_COSTOS_REALES",
        "AUTORIZAR_RETIRO",
      ],
    },
  },
}));
vi.mock("../identity", () => ({ useAuth: () => auth, AppHeader: () => null }));
vi.mock("./api", () => ({
  expenseApi: {
    metadata: vi.fn(),
    list: vi.fn(),
    create: vi.fn(),
    operation: vi.fn(),
  },
}));
const storage = "spiedo:gasto:9007199254740993:9007199254740994";
const saved: Expense = {
  id: "9007199254740995",
  operationId: "4cb65a92-48e4-4a76-833c-c7c8dddfaf4e",
  categoryId: "9007199254740996",
  category: "Servicios",
  date: businessToday(),
  concept: "Luz",
  amount: "12.30",
  disbursement: "CAJA",
  receipt: null,
  paid: "12.30",
  outstanding: "0.00",
  voided: false,
};
beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  vi.mocked(expenseApi.metadata).mockResolvedValue({
    categories: [{ id: saved.categoryId, name: "Servicios" }],
    canRecord: true,
  });
  vi.mocked(expenseApi.list).mockResolvedValue({
    items: [],
    page: 0,
    size: 24,
    total: "0",
  });
});
function page() {
  render(
    <MemoryRouter>
      <ExpensesPage />
    </MemoryRouter>,
  );
}
async function review() {
  const user = userEvent.setup();
  await user.click(
    await screen.findByRole("button", { name: "Registrar gasto" }),
  );
  await user.click(screen.getByLabelText("Tipo de gasto"));
  await user.click(screen.getByRole("option", { name: "Servicios" }));
  await user.type(screen.getByLabelText("¿En qué se gastó?"), "Luz");
  await user.type(screen.getByLabelText("Importe del gasto (Bs)"), "12,30");
  await user.selectOptions(screen.getByLabelText("¿Cómo se pagó?"), "CAJA");
  await user.click(screen.getByRole("button", { name: "Revisar gasto" }));
  return user;
}
describe("Registrar gastos con recuperación", () => {
  it("revisa el egreso de caja y confirma una sola vez con decimales exactos", async () => {
    vi.mocked(expenseApi.create).mockResolvedValue(saved);
    page();
    const user = await review();
    expect(screen.getByText(/se descontará el efectivo/)).toBeVisible();
    await user.dblClick(
      screen.getByRole("button", { name: "Confirmar gasto" }),
    );
    expect(
      await screen.findByRole("heading", { name: "Gasto registrado" }),
    ).toBeVisible();
    expect(expenseApi.create).toHaveBeenCalledTimes(1);
    expect(expenseApi.create).toHaveBeenCalledWith(
      "9007199254740994",
      expect.objectContaining({
        categoryId: saved.categoryId,
        amount: "12.30",
        disbursement: "CAJA",
      }),
    );
    expect(sessionStorage.getItem(storage)).toBeNull();
  });
  it("una respuesta perdida bloquea otro contenido hasta comprobar el mismo UUID", async () => {
    vi.mocked(expenseApi.create).mockRejectedValue(
      new Error("Respuesta perdida"),
    );
    vi.mocked(expenseApi.operation).mockResolvedValue(saved);
    page();
    const user = await review();
    await user.click(screen.getByRole("button", { name: "Confirmar gasto" }));
    expect(
      await screen.findByRole("button", { name: "Reintentar el mismo gasto" }),
    ).toBeDisabled();
    const key = sessionStorage.getItem(storage);
    expect(key).toMatch(/^[a-f0-9-]{36}$/);
    expect(sessionStorage.length).toBe(1);
    await user.click(screen.getByRole("button", { name: "Comprobar gasto" }));
    expect(
      await screen.findByRole("heading", { name: "Gasto registrado" }),
    ).toBeVisible();
    expect(expenseApi.operation).toHaveBeenCalledWith("9007199254740994", key);
    expect(expenseApi.create).toHaveBeenCalledTimes(1);
  });
  it("recargar conserva solo la clave y no habilita otro gasto sin verificación", async () => {
    sessionStorage.setItem(storage, saved.operationId!);
    vi.mocked(expenseApi.operation).mockRejectedValue(
      new ApiError({
        status: 404,
        title: "No existe",
        detail: "No existe",
        timestamp: "",
        instance: "",
      }),
    );
    page();
    expect(await screen.findByLabelText("Tipo de gasto")).toBeDisabled();
    await userEvent
      .setup()
      .click(screen.getByRole("button", { name: "Comprobar gasto" }));
    await waitFor(() =>
      expect(screen.getByLabelText("Tipo de gasto")).toBeEnabled(),
    );
    expect(sessionStorage.getItem(storage)).toBe(saved.operationId);
    expect(expenseApi.create).not.toHaveBeenCalled();
  });
});
