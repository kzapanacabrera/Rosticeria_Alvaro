import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Routes, Route } from "react-router-dom";
import { purchaseApi } from "./api";
import { NewPurchasePage } from "./NewPurchasePage";

vi.mock("./PurchaseLayout", () => ({
  usePurchaseScope: () => ({
    branch: "9007199254740993",
    user: "9007199254740994",
  }),
}));
vi.mock("./api", () => ({
  purchaseApi: { receive: vi.fn(), operation: vi.fn() },
}));
vi.mock("../../api/client", async (original) => ({
  ...(await original<typeof import("../../api/client")>()),
  default: {
    get: vi.fn(async (url: string) => ({
      data: url.endsWith("/presentations")
        ? {
            ingredientId: rice.id,
            name: rice.name,
            baseUnit: "kg",
            items: includeBase ? [sack, base] : [sack],
            units: [],
            canManage: true,
          }
        : url.endsWith(rice.id)
          ? rice
          : { items: [rice], page: 0, size: 100, total: "1" },
    })),
  },
}));
const rice = {
  id: "9007199254740995",
  name: "Arroz",
  unit: "kg",
  nature: "CRUDO",
  active: true,
};
const sack = {
  id: "9007199254740996",
  name: "Saco de 50 kg",
  unit: "paq",
  unitId: "6",
  factor: "50.000000",
};
const base = {
  id: "9007199254740997",
  name: "Unidad de inventario",
  unit: "kg",
  unitId: "2",
  factor: "1.000000",
};
let includeBase = true;
beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
  includeBase = true;
  vi.mocked(purchaseApi.receive).mockResolvedValue({
    id: "9007199254740998",
    branchId: "9007199254740993",
    document: "INTERNO",
    date: "2026-12-07",
    receivedAt: "2026-12-07T12:00:00Z",
    notes: null,
    total: "160.00",
    lines: [],
  });
});
function page() {
  render(
    <MemoryRouter initialEntries={[`/compras/nueva?insumo=${rice.id}`]}>
      <Routes>
        <Route path="/compras/nueva" element={<NewPurchasePage />} />
        <Route
          path="/compras/:id"
          element={<h1>Compra recibida en servidor</h1>}
        />
      </Routes>
    </MemoryRouter>,
  );
}
describe("Compra por la cantidad recibida", () => {
  it("elige kg aunque el primer registro sea un saco y conserva los IDs exactos", async () => {
    const user = userEvent.setup();
    page();
    await screen.findByLabelText("Cantidad recibida de Arroz (kg)");
    expect(
      screen.queryByLabelText("¿En qué presentación llegó?"),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Agregar a la compra" }),
    ).not.toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: /Quitar/ }),
    ).not.toBeInTheDocument();
    const quantity = screen.getByLabelText("Cantidad recibida de Arroz (kg)");
    expect(quantity).toHaveValue("");
    await user.type(quantity, "20");
    await user.type(
      screen.getByLabelText("Precio total de esta llegada (Bs)"),
      "160,00",
    );
    expect(
      screen.getByText("Entrarán 20 kg al inventario."),
    ).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Revisar compra" }));
    expect(purchaseApi.receive).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Confirmar llegada" }));
    await screen.findByRole("heading", { name: "Compra recibida en servidor" });
    expect(purchaseApi.receive).toHaveBeenCalledWith(
      "9007199254740993",
      expect.objectContaining({
        lines: [
          {
            ingredientId: rice.id,
            presentationId: base.id,
            quantity: "20",
            lineTotal: "160.00",
            factor: "1.000000",
          },
        ],
      }),
    );
  });
  it("no sustituye una unidad base ausente por un saco", async () => {
    includeBase = false;
    page();
    await screen.findByRole("alert");
    expect(
      screen.getByRole("button", { name: "Revisar compra" }),
    ).toBeDisabled();
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Falta la unidad base de este ingrediente",
    );
  });
  it("exige cantidad y precio total explícitos, sin convertir un campo vacío en cero", async () => {
    const user = userEvent.setup();
    page();
    const qty = await screen.findByLabelText("Cantidad recibida de Arroz (kg)");
    await user.type(qty, "20");
    await user.click(screen.getByRole("button", { name: "Revisar compra" }));
    expect(purchaseApi.receive).not.toHaveBeenCalled();
    expect(
      screen.queryByLabelText("Revisión de la compra"),
    ).not.toBeInTheDocument();
    await user.type(
      screen.getByLabelText("Precio total de esta llegada (Bs)"),
      "10,001",
    );
    await user.click(screen.getByRole("button", { name: "Revisar compra" }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      /completa la cantidad y el precio total/,
    );
    expect(purchaseApi.receive).not.toHaveBeenCalled();
  });
  it("comprueba una respuesta perdida con la misma identificación sin duplicar la llegada", async () => {
    const user = userEvent.setup();
    page();
    await user.type(
      await screen.findByLabelText("Cantidad recibida de Arroz (kg)"),
      "3",
    );
    await user.type(
      screen.getByLabelText("Precio total de esta llegada (Bs)"),
      "100",
    );
    vi.mocked(purchaseApi.receive).mockRejectedValueOnce(
      new Error("sin conexión"),
    );
    await user.click(screen.getByRole("button", { name: "Revisar compra" }));
    const receipt = {
      id: "12",
      branchId: "9007199254740993",
      document: "INTERNO",
      date: "2026-12-07",
      receivedAt: "2026-12-07T12:00:00Z",
      notes: null,
      total: "100.00",
      lines: [],
    };
    vi.mocked(purchaseApi.operation).mockResolvedValueOnce(receipt);
    await user.click(screen.getByRole("button", { name: "Confirmar llegada" }));
    await screen.findByRole("heading", { name: "Compra recibida en servidor" });
    const sent = vi.mocked(purchaseApi.receive).mock.calls[0][1];
    expect(purchaseApi.operation).toHaveBeenCalledWith(
      "9007199254740993",
      sent.operationId,
    );
    expect(purchaseApi.receive).toHaveBeenCalledTimes(1);
    expect(
      sessionStorage.getItem("spiedo:compra:9007199254740994:9007199254740993"),
    ).toBeNull();
  });
  it("limpiar el ingrediente borra cantidades e importes y permite empezar de nuevo", async () => {
    const user = userEvent.setup();
    page();
    await user.type(
      await screen.findByLabelText("Cantidad recibida de Arroz (kg)"),
      "20",
    );
    await user.type(
      screen.getByLabelText("Precio total de esta llegada (Bs)"),
      "160",
    );
    await user.click(screen.getByRole("button", { name: "Limpiar selección" }));
    expect(
      screen.queryByLabelText("Precio total de esta llegada (Bs)"),
    ).not.toBeInTheDocument();
    expect(
      screen.getByRole("button", { name: "Revisar compra" }),
    ).toBeDisabled();
    await user.click(screen.getByLabelText("Existencia o ingrediente"));
    await user.click(await screen.findByRole("option", { name: "Arroz (kg)" }));
    expect(
      screen.getByLabelText("Cantidad recibida de Arroz (kg)"),
    ).toHaveValue("");
    expect(
      screen.getByLabelText("Precio total de esta llegada (Bs)"),
    ).toHaveValue("");
    expect(purchaseApi.receive).not.toHaveBeenCalled();
  });
});
