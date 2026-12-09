import { act, renderHook, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { useResource } from "./useResource";

describe("Actualización de listas operativas", () => {
  it("conserva la última lista al fallar una actualización y muestra el error", async () => {
    const load = vi
      .fn()
      .mockResolvedValueOnce(["Pedido de prueba"])
      .mockRejectedValueOnce(new Error("Sin conexión"));
    const { result } = renderHook(() => useResource("sucursal-1", load, true));
    await waitFor(() =>
      expect(result.current.data).toEqual(["Pedido de prueba"]),
    );
    const reload = result.current.reload;
    act(() => reload());
    await waitFor(() => expect(result.current.error).toContain("conexión"));
    expect(result.current.data).toEqual(["Pedido de prueba"]);
    expect(result.current.reload).toBe(reload);
  });
  it("no muestra datos del local anterior cuando cambia la sucursal", async () => {
    const load = vi
      .fn()
      .mockResolvedValueOnce(["Pedido del local anterior"])
      .mockRejectedValueOnce(new Error("Sin acceso"));
    const { result, rerender } = renderHook(
      ({ branch }) => useResource(branch, load, true),
      { initialProps: { branch: "1" } },
    );
    await waitFor(() =>
      expect(result.current.data).toEqual(["Pedido del local anterior"]),
    );
    rerender({ branch: "2" });
    expect(result.current.data).toBeUndefined();
    await waitFor(() => expect(result.current.error).toBeTruthy());
    expect(result.current.data).toBeUndefined();
  });
});
