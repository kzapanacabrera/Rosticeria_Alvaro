import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter } from "react-router-dom";
import { DashboardPage } from "./DashboardPage";
import { dashboardApi } from "./api";
import { Dashboard, Totals } from "./types";
import { ApiError } from "../../api/client";
import { businessToday, monthPeriod, presetPeriod } from "../../shared/periods";

const auth = vi.hoisted(() => ({
  session: {
    user: { id: "9007199254740993", fullName: "Dueña" },
    activeBranch: {
      id: "9007199254740994",
      name: "Central",
      permissions: ["VER_MARGENES_UTILIDAD", "VER_COSTOS_REALES"],
    },
  },
}));
vi.mock("../identity", () => ({ useAuth: () => auth, AppHeader: () => null }));
vi.mock("../payments/AdministrativePaymentsPage", () => ({
  TreasurySummary: () => null,
}));
vi.mock("./api", () => ({ dashboardApi: { read: vi.fn() } }));
const totals: Totals = {
  orders: "0",
  sales: "0.00",
  refunds: "0.00",
  netSales: "0.00",
  collected: "0.00",
  supplyCost: "0.00",
  commissions: "0.00",
  purchases: "0.00",
  purchaseCount: "0",
  expenses: "0.00",
  losses: "0.00",
  pendingCosts: "0",
  estimatedCommissions: "0",
  grossProfit: "0.00",
  result: "0.00",
  averageTicket: "0.00",
};
function data(): Dashboard {
  return {
    from: businessToday(),
    to: businessToday(),
    previousFrom: "2026-11-01",
    previousTo: "2026-11-01",
    generatedAt: new Date().toISOString(),
    totals: { ...totals },
    previous: { ...totals },
    days: [],
    bestSellers: [],
    bestContributors: [],
    payments: [],
    expenseGroups: [],
    operations: {
      waitingOrdersNow: "0",
      lowStockCount: "0",
      stockValueNow: "0.00",
    },
    lowStock: [],
    closedCash: [],
  };
}
beforeEach(() => {
  vi.resetAllMocks();
  auth.session.activeBranch.permissions = [
    "VER_MARGENES_UTILIDAD",
    "VER_COSTOS_REALES",
  ];
  vi.mocked(dashboardApi.read).mockResolvedValue(data());
});
function page() {
  render(
    <MemoryRouter>
      <DashboardPage />
    </MemoryRouter>,
  );
}
describe("Panel del dueño", () => {
  it("muestra dinero pagado sin bloquear por costos de recetas pendientes", async () => {
    const d = data();
    d.totals.pendingCosts = "3";
    d.totals.result = null;
    d.moneyFlow = {
      sales: "100.00",
      purchasesPaid: "30.00",
      expensesPaid: "10.00",
      advances: "5.00",
      withdrawals: "2.00",
      extraIncome: "7.00",
      result: "60.00",
    };
    d.previousMoneyFlow = d.moneyFlow;
    d.moneyDays = [
      {
        date: businessToday(),
        sales: "100.00",
        purchases: "30.00",
        expenses: "10.00",
      },
    ];
    vi.mocked(dashboardApi.read).mockResolvedValue(d);
    page();
    await screen.findByRole("heading", {
      name: "Entradas y salidas del período",
    });
    expect(screen.getAllByText("Resultado de dinero")).toHaveLength(2);
    expect(screen.getAllByText(/60,00/)).toHaveLength(2);
    expect(screen.queryByText("Por completar")).not.toBeInTheDocument();
    await userEvent.setup().click(screen.getByText("Cómo leer este resumen"));
    expect(screen.getByText(/la pagas el martes/)).toBeVisible();
    expect(screen.getByText(/Adelantos entregados/)).toBeVisible();
  });

  it("muestra vacío real, costos y resultado diferenciados y permite mes completo", async () => {
    page();
    expect(
      await screen.findByText(/No hay ventas registradas en estas fechas/),
    ).toBeVisible();
    expect(
      screen.getByRole("heading", { name: "Resumen del negocio" }),
    ).toBeVisible();
    await userEvent
      .setup()
      .click(screen.getByRole("button", { name: "Este mes" }));
    await waitFor(() =>
      expect(dashboardApi.read).toHaveBeenLastCalledWith(
        "9007199254740994",
        presetPeriod("month"),
      ),
    );
    expect(screen.getByText(/no confirma su pago/)).toBeVisible();
  });
  it("aplica un rango solo al confirmar y rechaza fechas invertidas sin otra consulta", async () => {
    page();
    await screen.findByText(/No hay ventas registradas/);
    const user = userEvent.setup();
    await user.clear(screen.getByLabelText("Desde"));
    await user.type(screen.getByLabelText("Desde"), "2026-10-01");
    await user.clear(screen.getByLabelText("Hasta"));
    await user.type(screen.getByLabelText("Hasta"), "2026-10-31");
    expect(dashboardApi.read).toHaveBeenCalledTimes(1);
    await user.click(screen.getByRole("button", { name: "Ver período" }));
    await waitFor(() =>
      expect(dashboardApi.read).toHaveBeenLastCalledWith(
        "9007199254740994",
        monthPeriod("2026-10"),
      ),
    );
    await user.clear(screen.getByLabelText("Desde"));
    await user.type(screen.getByLabelText("Desde"), "2026-11-03");
    await user.click(screen.getByRole("button", { name: "Ver período" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Revisa las fechas",
    );
    expect(dashboardApi.read).toHaveBeenCalledTimes(2);
  });
  it("no presenta ganancia cero cuando falta el costo de una venta", async () => {
    const d = data();
    d.totals = {
      ...totals,
      orders: "1",
      pendingCosts: "1",
      grossProfit: null,
      result: null,
    };
    vi.mocked(dashboardApi.read).mockResolvedValue(d);
    page();
    expect(
      await screen.findByText(/Hay 1 ventas o pérdidas con costos pendientes/),
    ).toBeVisible();
    expect(screen.getAllByText("Por completar").length).toBeGreaterThan(0);
  });
  it("reintenta la misma consulta después de un error y no conserva cifras de otro rango", async () => {
    vi.mocked(dashboardApi.read)
      .mockRejectedValueOnce(
        new ApiError({
          status: 503,
          title: "Error",
          detail: "Conexión interrumpida",
          instance: "",
          timestamp: "",
        }),
      )
      .mockResolvedValueOnce(data());
    page();
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Conexión interrumpida",
    );
    await userEvent
      .setup()
      .click(screen.getByRole("button", { name: "Volver a intentar" }));
    expect(await screen.findByText(/No hay ventas registradas/)).toBeVisible();
    expect(dashboardApi.read).toHaveBeenCalledTimes(2);
  });
  it("un cajero no solicita el endpoint financiero", () => {
    auth.session.activeBranch.permissions = ["CREAR_ORDEN"];
    page();
    expect(screen.getByRole("alert")).toHaveTextContent("no tiene permiso");
    expect(dashboardApi.read).not.toHaveBeenCalled();
  });
});
