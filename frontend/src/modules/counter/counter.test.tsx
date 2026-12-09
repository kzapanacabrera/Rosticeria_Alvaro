import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { OrderBasket } from "./OrderBasket";
import { BasketLine, MenuProduct } from "./types";
import { amount, cents } from "../../shared/exact";

const product: MenuProduct = {
  id: "9007199254740993",
  name: "1/4 pollo",
  category: "Pollos",
  price: "25.10",
  imageUrl: null,
  available: true,
  unavailableReason: null,
};
describe("Pedido sencillo", () => {
  it("suma importes exactos y permite corregir cantidades antes de finalizar", async () => {
    const finish = vi.fn();
    function Basket() {
      const [lines, setLines] = useState<BasketLine[]>([{ product, count: 3 }]);
      return (
        <OrderBasket
          lines={lines}
          modality="PARA_LLEVAR"
          busy={false}
          onModality={() => {}}
          onCount={(id, count) =>
            setLines((current) =>
              current.flatMap((line) =>
                line.product.id === id
                  ? count > 0
                    ? [{ ...line, count }]
                    : []
                  : [line],
              ),
            )
          }
          onFinish={finish}
          finishLabel="Finalizar pedido"
        />
      );
    }
    const user = userEvent.setup();
    render(<Basket />);
    expect(screen.getByText("Total del pedido").nextSibling).toHaveTextContent(
      "Bs 75,30",
    );
    await user.click(
      screen.getByRole("button", { name: "Quitar uno de 1/4 pollo" }),
    );
    expect(screen.getByText("Total del pedido").nextSibling).toHaveTextContent(
      "Bs 50,20",
    );
    await user.click(
      screen.getByRole("button", { name: "Quitar 1/4 pollo del pedido" }),
    );
    expect(
      screen.getByRole("button", { name: "Finalizar pedido" }),
    ).toBeDisabled();
    expect(finish).not.toHaveBeenCalled();
  });
  it("bloquea finalizar y modificar cantidades durante la confirmación", () => {
    render(
      <OrderBasket
        lines={[{ product, count: 1 }]}
        modality="SALON"
        busy
        onModality={() => {}}
        onCount={() => {}}
        onFinish={() => {}}
        finishLabel="Finalizar pedido"
      />,
    );
    expect(screen.getByRole("button", { name: "Comprobando…" })).toBeDisabled();
    expect(
      screen.getByRole("button", { name: "Agregar uno de 1/4 pollo" }),
    ).toBeDisabled();
    expect(screen.getByRole("radio", { name: "Para llevar" })).toBeDisabled();
  });
  it("mantiene centavos y cambio sin redondeos de coma flotante", () => {
    expect(amount(cents("0.10") + cents("0.20"))).toBe("0.30");
    expect(amount(cents("100.00") - cents("75.30"))).toBe("24.70");
    expect(() => cents("25.105")).toThrow();
  });
});
