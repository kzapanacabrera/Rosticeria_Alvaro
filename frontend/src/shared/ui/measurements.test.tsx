import { describe, it, expect, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { useState, type FormEvent } from "react";
import { ConversionCalculator } from "./ConversionCalculator";
import { MeasuredQuantity } from "./MeasuredQuantity";
function Quantity() {
  const [v, setV] = useState("0.06");
  return (
    <>
      <MeasuredQuantity
        id="rice"
        label="Cantidad de arroz"
        value={v}
        unit="kg"
        onChange={setV}
        quickPortions
      />
      <span data-testid="stored">{v}</span>
    </>
  );
}
describe("Captura de cantidades y calculadora", () => {
  it("la calculadora permanece oculta hasta abrirla y se cierra con Escape", async () => {
    const user = userEvent.setup();
    render(<ConversionCalculator />);
    expect(
      screen.queryByLabelText("Cantidad a convertir"),
    ).not.toBeInTheDocument();
    const trigger = screen.getByRole("button", {
      name: "Calculadora de conversión",
    });
    await user.click(trigger);
    const input = screen.getByLabelText("Cantidad a convertir");
    expect(screen.getByRole("status")).toHaveTextContent("1000 g");
    await user.selectOptions(screen.getByLabelText("De"), "g");
    await user.selectOptions(screen.getByLabelText("A"), "kg");
    await user.clear(input);
    await user.type(input, "60");
    expect(screen.getByRole("status")).toHaveTextContent("0,06 kg");
    await user.keyboard("{Escape}");
    expect(
      screen.queryByLabelText("Cantidad a convertir"),
    ).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
  });
  it("el cambio de unidad no altera la cantidad guardada y los gramos se normalizan", async () => {
    const user = userEvent.setup();
    render(<Quantity />);
    expect(screen.getByLabelText("Cantidad de arroz (kg)")).toHaveValue("0.06");
    await user.selectOptions(
      screen.getByLabelText("Unidad para cantidad de arroz"),
      "g",
    );
    expect(screen.getByLabelText("Cantidad de arroz (g)")).toHaveValue("60");
    expect(screen.getByTestId("stored")).toHaveTextContent("0.06");
    await user.click(screen.getByRole("button", { name: "100 g" }));
    expect(screen.getByTestId("stored")).toHaveTextContent("0.1");
    expect(screen.getByLabelText("Cantidad de arroz (g)")).toHaveValue("100");
  });
  it("una conversión no representable no conserva un consumo anterior válido", async () => {
    const user = userEvent.setup();
    render(<Quantity />);
    await user.selectOptions(
      screen.getByLabelText("Unidad para cantidad de arroz"),
      "g",
    );
    const input = screen.getByLabelText("Cantidad de arroz (g)");
    await user.clear(input);
    await user.type(input, "0,000001");
    expect(screen.getByTestId("stored")).toBeEmptyDOMElement();
    expect(input).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByText(/más de seis decimales/)).toBeInTheDocument();
  });
  it("usar Enter en la calculadora no guarda el formulario que la contiene", async () => {
    const save = vi.fn((e: FormEvent) => e.preventDefault());
    const user = userEvent.setup();
    render(
      <form onSubmit={save}>
        <ConversionCalculator />
        <button type="submit">Guardar ingrediente</button>
      </form>,
    );
    await user.click(
      screen.getByRole("button", { name: "Calculadora de conversión" }),
    );
    await user.click(screen.getByLabelText("Cantidad a convertir"));
    await user.keyboard("{Enter}");
    expect(save).not.toHaveBeenCalled();
  });
});
