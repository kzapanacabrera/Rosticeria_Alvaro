import { useState } from "react";
import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { Combobox, type ComboboxProps } from "./Combobox";

const options = [
  { value: "9007199254740993", label: "Ají extra" },
  { value: "9007199254740994", label: "Papas amarillas" },
  { value: "9007199254740995", label: "Piña", disabled: true },
  { value: "9007199254740996", label: "Pollo cocido" },
];
function Field({
  initial = "",
  ...props
}: Partial<ComboboxProps> & { initial?: string }) {
  const [value, onChange] = useState(initial);
  return (
    <>
      <label htmlFor="choice">Ingrediente</label>
      <Combobox
        id="choice"
        value={value}
        onChange={onChange}
        options={options}
        placeholder="Elige un ingrediente"
        {...props}
      />
      <output aria-label="Identificador">{value}</output>
      <button type="button">Después</button>
    </>
  );
}
describe("Selector con búsqueda integrada", () => {
  it("abre todas las opciones al enfocar, aunque ya exista una selección", async () => {
    const user = userEvent.setup();
    render(<Field initial={options[1].value} />);
    const field = screen.getByRole("combobox", { name: "Ingrediente" });
    expect(field).toHaveValue("Papas amarillas");
    await user.tab();
    expect(field).toHaveAttribute("aria-expanded", "true");
    expect(screen.getAllByRole("option")).toHaveLength(4);
    expect(
      screen.getByRole("option", { name: "Papas amarillas" }),
    ).toHaveAttribute("aria-selected", "true");
  });
  it("filtra coincidencias parciales sin distinguir mayúsculas ni tildes y conserva BIGINT exacto", async () => {
    const user = userEvent.setup();
    render(<Field />);
    const field = screen.getByLabelText("Ingrediente");
    await user.type(field, "AJI");
    expect(screen.getAllByRole("option")).toHaveLength(1);
    await user.click(screen.getByRole("option", { name: "Ají extra" }));
    expect(field).toHaveValue("Ají extra");
    expect(field).toHaveAttribute("aria-expanded", "false");
    expect(screen.getByLabelText("Identificador")).toHaveTextContent(
      "9007199254740993",
    );
    await user.click(field);
    expect(screen.getAllByRole("option")).toHaveLength(4);
  });
  it("recorre con flechas, omite opciones deshabilitadas y Enter no envía el formulario", async () => {
    const user = userEvent.setup();
    const submit = vi.fn((event) => event.preventDefault());
    render(
      <form onSubmit={submit}>
        <Field />
        <button>Guardar</button>
      </form>,
    );
    await user.click(screen.getByLabelText("Ingrediente"));
    await user.keyboard("{ArrowDown}{ArrowDown}{Enter}");
    expect(screen.getByLabelText("Ingrediente")).toHaveValue("Pollo cocido");
    expect(submit).not.toHaveBeenCalled();
    await user.click(screen.getByLabelText("Ingrediente"));
    await user.keyboard("{ArrowUp}{Enter}");
    expect(screen.getByLabelText("Ingrediente")).toHaveValue("Papas amarillas");
  });
  it("la X vacía la selección y la búsqueda, devuelve el foco y ofrece la lista completa", async () => {
    const user = userEvent.setup();
    render(<Field initial={options[0].value} />);
    await user.click(screen.getByRole("button", { name: "Limpiar selección" }));
    expect(screen.getByLabelText("Ingrediente")).toHaveValue("");
    expect(screen.getByLabelText("Ingrediente")).toHaveFocus();
    expect(screen.getByLabelText("Identificador")).toBeEmptyDOMElement();
    expect(screen.getAllByRole("option")).toHaveLength(4);
    await user.type(screen.getByLabelText("Ingrediente"), "pollo");
    await user.click(screen.getByRole("button", { name: "Limpiar selección" }));
    expect(screen.getAllByRole("option")).toHaveLength(4);
  });
  it("buscar otro registro elimina el identificador anterior y un texto libre no satisface required", async () => {
    const user = userEvent.setup();
    render(<Field required initial={options[0].value} />);
    const field = screen.getByLabelText("Ingrediente");
    await user.clear(field);
    await user.type(field, "no existe");
    expect(screen.getByLabelText("Identificador")).toBeEmptyDOMElement();
    expect(screen.getByText("No se encontraron coincidencias")).toBeVisible();
    expect(field).toBeInvalid();
    await user.keyboard("{Enter}");
    expect(screen.getByLabelText("Identificador")).toBeEmptyDOMElement();
  });
  it("Escape y Tab cierran sin elegir automáticamente", async () => {
    const user = userEvent.setup();
    render(<Field initial={options[1].value} />);
    const field = screen.getByLabelText("Ingrediente");
    await user.click(field);
    await user.keyboard("{Escape}");
    expect(field).toHaveValue("Papas amarillas");
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    await user.clear(field);
    await user.type(field, "pollo");
    await user.tab();
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
    expect(screen.getByLabelText("Identificador")).toBeEmptyDOMElement();
  });
  it("mantiene creación rápida y distingue carga y error de una búsqueda sin coincidencias", async () => {
    const user = userEvent.setup();
    const retry = vi.fn();
    const { rerender } = render(
      <Field
        options={[]}
        loading
        footer={<a href="/crear">Crear ingrediente</a>}
      />,
    );
    await user.click(screen.getByLabelText("Ingrediente"));
    expect(screen.getByText("Cargando opciones…")).toBeVisible();
    expect(
      screen.queryByText("No se encontraron coincidencias"),
    ).not.toBeInTheDocument();
    rerender(
      <Field
        options={[]}
        error="Falló la conexión"
        onRetry={retry}
        footer={<a href="/crear">Crear ingrediente</a>}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Reintentar" }));
    expect(retry).toHaveBeenCalledOnce();
    expect(
      screen.getByRole("link", { name: "Crear ingrediente" }),
    ).toBeVisible();
    rerender(
      <Field options={[]} footer={<a href="/crear">Crear ingrediente</a>} />,
    );
    expect(screen.getByText("No se encontraron coincidencias")).toBeVisible();
  });
  it("respeta el bloqueo de un formulario durante una operación", async () => {
    const user = userEvent.setup();
    render(
      <fieldset disabled>
        <Field initial={options[1].value} />
      </fieldset>,
    );
    expect(screen.getByLabelText("Ingrediente")).toBeDisabled();
    await user.click(screen.getByLabelText("Ingrediente"));
    expect(screen.queryByRole("listbox")).not.toBeInTheDocument();
  });
  it("no permite cambiar el registro si el formulario se bloquea con la lista abierta", async () => {
    const user = userEvent.setup();
    const { rerender } = render(
      <fieldset>
        <Field />
      </fieldset>,
    );
    await user.click(screen.getByLabelText("Ingrediente"));
    rerender(
      <fieldset disabled>
        <Field />
      </fieldset>,
    );
    await user.click(screen.getByRole("option", { name: "Ají extra" }));
    expect(screen.getByLabelText("Identificador")).toBeEmptyDOMElement();
  });
});
