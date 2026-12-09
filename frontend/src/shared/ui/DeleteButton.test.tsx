import { describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { DeleteButton } from "./DeleteButton";
import { ApiError } from "../../api/client";

function setup(
  remove = vi.fn<() => Promise<unknown>>().mockResolvedValue(undefined),
) {
  const onRemoved = vi.fn();
  render(
    <DeleteButton
      name="Papa"
      kind="ingrediente"
      description="Conserva sus movimientos."
      remove={remove}
      onRemoved={onRemoved}
    />,
  );
  return { user: userEvent.setup(), remove, onRemoved };
}
describe("Confirmación de eliminación", () => {
  it("explica la acción, enfoca Cancelar y permite salir sin eliminar", async () => {
    const { user, remove, onRemoved } = setup();
    const trigger = screen.getByRole("button", {
      name: "Eliminar ingrediente: Papa",
    });
    await user.click(trigger);
    expect(screen.getByRole("alertdialog")).toHaveAccessibleName(
      "¿Eliminar «Papa»?",
    );
    expect(screen.getByRole("button", { name: "Cancelar" })).toHaveFocus();
    await user.keyboard("{Shift>}{Tab}{/Shift}");
    expect(screen.getByRole("button", { name: "Sí, eliminar" })).toHaveFocus();
    await user.keyboard("{Tab}");
    expect(screen.getByRole("button", { name: "Cancelar" })).toHaveFocus();
    await user.keyboard("{Escape}");
    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
    expect(trigger).toHaveFocus();
    expect(remove).not.toHaveBeenCalled();
    expect(onRemoved).not.toHaveBeenCalled();
  });
  it("una confirmación espera al servidor y bloquea los dobles clics", async () => {
    let finish!: () => void;
    const remove = vi.fn(
      () =>
        new Promise<void>((resolve) => {
          finish = resolve;
        }),
    );
    const { user, onRemoved } = setup(remove);
    await user.click(
      screen.getByRole("button", { name: "Eliminar ingrediente: Papa" }),
    );
    await user.dblClick(screen.getByRole("button", { name: "Sí, eliminar" }));
    expect(remove).toHaveBeenCalledTimes(1);
    expect(onRemoved).not.toHaveBeenCalled();
    expect(screen.getByRole("button", { name: "Cancelar" })).toBeDisabled();
    await user.keyboard("{Escape}");
    expect(screen.getByRole("alertdialog")).toBeInTheDocument();
    finish();
    await waitFor(() => expect(onRemoved).toHaveBeenCalledOnce());
    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
  });
  it("si el servidor lo impide muestra la razón, conserva el registro y permite cancelar", async () => {
    const remove = vi.fn<() => Promise<unknown>>().mockRejectedValue(
      new ApiError({
        status: 409,
        title: "No se puede eliminar",
        detail: "Tiene existencias en otro local.",
        instance: "",
        timestamp: "",
      }),
    );
    const { user, onRemoved } = setup(remove);
    await user.click(
      screen.getByRole("button", { name: "Eliminar ingrediente: Papa" }),
    );
    await user.click(screen.getByRole("button", { name: "Sí, eliminar" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Tiene existencias en otro local.",
    );
    expect(onRemoved).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "Cancelar" }));
    expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
  });
});
