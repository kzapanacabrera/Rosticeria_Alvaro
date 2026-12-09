import { beforeAll, describe, expect, it, vi } from "vitest";
import { render, screen, cleanup } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { ConfigureOrderDialog } from "./ConfigureOrderDialog";
import { TicketView } from "../printing/TicketView";
import { OrderSpecifications } from "./OrderSpecifications";
import type { MenuProduct, Receipt } from "./types";
beforeAll(() => {
  HTMLDialogElement.prototype.showModal = function () {
    this.setAttribute("open", "");
  };
  HTMLDialogElement.prototype.close = function () {
    this.removeAttribute("open");
  };
});
const product: MenuProduct = {
  id: "9007199254740993",
  name: "Plato de pollo",
  category: "Pollos",
  imageUrl: null,
  price: "25.00",
  available: true,
  unavailableReason: null,
  options: [
    {
      id: "9007199254740994",
      name: "Arroz",
      exclusiveGroup: null,
      groupId: "7",
      groupName: "Acompañamiento",
    },
    {
      id: "9007199254740995",
      name: "Fideo",
      exclusiveGroup: null,
      groupId: "7",
      groupName: "Acompañamiento",
    },
  ],
  choices: {
    enabled: true,
    revision: "5",
    groups: [{ id: "7", name: "Acompañamiento", minimum: 1, maximum: 1 }],
  },
};
describe("Preparación y precio del pedido", () => {
  it("exige la pregunta obligatoria y reemplaza una alternativa sin seleccionar ambas", async () => {
    const user = userEvent.setup(),
      save = vi.fn();
    render(
      <ConfigureOrderDialog product={product} close={() => {}} save={save} />,
    );
    await user.click(screen.getByRole("button", { name: "Agregar al pedido" }));
    expect(screen.getByRole("alert")).toHaveTextContent(
      "Completa Acompañamiento",
    );
    expect(save).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Arroz" }));
    await user.click(screen.getByRole("button", { name: "Fideo" }));
    expect(screen.getByRole("button", { name: "Arroz" })).toHaveAttribute(
      "aria-pressed",
      "false",
    );
    await user.click(screen.getByRole("button", { name: "Agregar al pedido" }));
    expect(save).toHaveBeenCalledWith(["9007199254740995"], "25.00");
  });
  it("no aplica un precio por defecto y acepta otro importe exacto dentro del rango", async () => {
    const user = userEvent.setup(),
      save = vi.fn();
    render(
      <ConfigureOrderDialog
        product={{
          ...product,
          options: [],
          choices: { enabled: false, revision: "6", groups: [] },
          pricing: {
            variable: true,
            minimum: "80.00",
            maximum: "85.00",
            quickPrices: ["80.00", "85.00"],
            revision: "3",
          },
        }}
        close={() => {}}
        save={save}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Agregar al pedido" }));
    expect(save).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Otro importe" }));
    await user.type(screen.getByLabelText("Precio elegido (Bs)"), "85,01");
    await user.click(screen.getByRole("button", { name: "Agregar al pedido" }));
    expect(screen.getByRole("alert")).toHaveTextContent("rango");
    await user.clear(screen.getByLabelText("Precio elegido (Bs)"));
    await user.type(screen.getByLabelText("Precio elegido (Bs)"), "82,50");
    await user.click(screen.getByRole("button", { name: "Agregar al pedido" }));
    expect(save).toHaveBeenCalledWith([], "82.50");
  });
  it("conserva las elecciones al modificar una preparación y permite un toque de precio", async () => {
    const user = userEvent.setup(),
      save = vi.fn();
    const p = {
      ...product,
      pricing: {
        variable: true,
        minimum: "80.00",
        maximum: "85.00",
        quickPrices: ["80.00", "85.00"],
        revision: "2",
      },
    };
    render(
      <ConfigureOrderDialog
        product={p}
        line={{
          product: { ...p, price: "80.00" },
          count: 2,
          lineId: "x",
          optionIds: ["9007199254740995"],
        }}
        close={() => {}}
        save={save}
      />,
    );
    expect(screen.getByRole("button", { name: "Fideo" })).toHaveAttribute(
      "aria-pressed",
      "true",
    );
    await user.click(screen.getByRole("button", { name: "Bs 85,00" }));
    await user.click(screen.getByRole("button", { name: "Guardar cambios" }));
    expect(save).toHaveBeenCalledWith(["9007199254740995"], "85.00");
  });
  it("separa el ticket nuevo de las especificaciones y conserva la presentación de tickets anteriores", () => {
    const ticket: Receipt = {
      operationId: "op",
      orderId: "1",
      branchId: "1",
      businessName: "Alvaro",
      branchName: "Central",
      address: "Calle",
      number: "SP-261207-1",
      issuedAt: "2026-12-07T12:00:00Z",
      modality: "SALON",
      lines: [
        {
          productId: product.id,
          name: product.name,
          quantity: 1,
          unitPrice: "85.00",
          total: "85.00",
          recipeId: "1",
          options: [product.options![1]],
        },
      ],
      total: "85.00",
      paymentMethod: "Efectivo",
      received: "100.00",
      change: "15.00",
      copy: false,
      hideOrderOptions: true,
    };
    const { unmount } = render(<TicketView ticket={ticket} />);
    expect(screen.queryByText("Fideo")).not.toBeInTheDocument();
    expect(screen.getByText("Plato de pollo")).toBeInTheDocument();
    unmount();
    render(<OrderSpecifications lines={ticket.lines} />);
    expect(screen.getByText("Acompañamiento: Fideo")).toBeInTheDocument();
    cleanup();
    render(<TicketView ticket={{ ...ticket, hideOrderOptions: undefined }} />);
    expect(screen.getByText("Fideo")).toBeInTheDocument();
  });
});
