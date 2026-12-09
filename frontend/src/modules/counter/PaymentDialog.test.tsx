import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { PaymentDialog } from "./PaymentDialog";
import { Quote } from "./types";

const quote: Quote = {
  total: "85.00",
  lines: [
    {
      productId: "9007199254740993",
      name: "Pollo",
      quantity: 1,
      unitPrice: "85.00",
      total: "85.00",
      recipeId: "9007199254740994",
      options: [{ id: "7", name: "Pechuga", exclusiveGroup: "CORTE" }],
    },
  ],
};
const methods = [
  { id: "1", name: "Efectivo", group: "EFECTIVO" },
  { id: "2", name: "QR", group: "QR" },
];
beforeAll(() => {
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});
function setup(busy = false) {
  const confirm = vi.fn();
  render(
    <PaymentDialog
      quote={quote}
      methods={methods}
      busy={busy}
      error=""
      close={vi.fn()}
      confirm={confirm}
    />,
  );
  return { confirm, user: userEvent.setup() };
}
describe("Cobro rápido y combinado", () => {
  it("calcula el vuelto con un toque y permite monto exacto", async () => {
    const { user, confirm } = setup();
    expect(screen.getByText("Pechuga")).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Bs 100" }));
    expect(screen.getByLabelText("Dinero recibido (Bs)")).toHaveValue("100,00");
    expect(screen.getByText("Bs 15,00")).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Monto exacto" }));
    expect(screen.getByText("Bs 0,00")).toBeVisible();
    await user.click(
      screen.getByRole("button", { name: "Cobrar e imprimir ticket" }),
    );
    expect(confirm).toHaveBeenCalledWith([
      { methodId: "1", amount: "85.00", received: "85.00", reference: null },
    ]);
  });
  it("reparte Bs 85 en efectivo 50 y QR 35, con vuelto de Bs 50 al recibir 100", async () => {
    const { user, confirm } = setup();
    await user.selectOptions(screen.getByLabelText("¿Cómo paga?"), "MIXED");
    await user.type(screen.getByLabelText("Parte en efectivo (Bs)"), "50");
    expect(screen.getByLabelText("Resto por QR (Bs)")).toHaveTextContent(
      "Bs 35,00",
    );
    await user.click(screen.getByRole("button", { name: "Bs 100" }));
    expect(screen.getByText("Bs 50,00")).toBeVisible();
    await user.type(
      screen.getByLabelText("Referencia del pago confirmado"),
      "QR-PRUEBA",
    );
    await user.click(
      screen.getByRole("button", { name: "Cobrar e imprimir ticket" }),
    );
    expect(confirm).toHaveBeenCalledWith([
      { methodId: "1", amount: "50.00", received: "100.00", reference: null },
      {
        methodId: "2",
        amount: "35.00",
        received: "35.00",
        reference: "QR-PRUEBA",
      },
    ]);
  });
  it("rechaza efectivo insuficiente sin registrar el pedido", async () => {
    const { user, confirm } = setup();
    await user.click(screen.getByRole("button", { name: "Bs 20" }));
    await user.click(
      screen.getByRole("button", { name: "Cobrar e imprimir ticket" }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("no alcanza");
    expect(confirm).not.toHaveBeenCalled();
  });
  it("rechaza un reparto mayor al total incluso si se envía el formulario directamente", async () => {
    const { user, confirm } = setup();
    await user.selectOptions(screen.getByLabelText("¿Cómo paga?"), "MIXED");
    await user.type(screen.getByLabelText("Parte en efectivo (Bs)"), "100");
    fireEvent.submit(
      screen
        .getByRole("button", { name: "Cobrar e imprimir ticket" })
        .closest("form")!,
    );
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "menor que el total",
    );
    expect(confirm).not.toHaveBeenCalled();
  });
  it("bloquea botones y envíos mientras se registra el cobro", () => {
    const { confirm } = setup(true);
    expect(screen.getByRole("button", { name: "Bs 100" })).toBeDisabled();
    fireEvent.submit(
      screen
        .getByRole("button", { name: "Registrando venta…" })
        .closest("form")!,
    );
    expect(confirm).not.toHaveBeenCalled();
  });
});
