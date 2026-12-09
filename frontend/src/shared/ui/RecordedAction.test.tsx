import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import client, { ApiError } from "../../api/client";
import { RecordedAction } from "./RecordedAction";
vi.mock("../../api/client", async (original) => ({
  ...(await original<typeof import("../../api/client")>()),
  default: { post: vi.fn(), get: vi.fn() },
}));
vi.mock("../../api/csrf", () => ({
  csrfHeaders: async () => ({ "X-CSRF-TOKEN": "test" }),
}));
const saved = vi.fn(),
  storage = "operation-test",
  key = "8aa1ee32-e012-4983-97f0-c6903b106a64";
const result = { key, kind: "TESORERIA", id: "9007199254740993" };
const failure = (status: number) =>
  new ApiError({
    title: "Error",
    detail: "Sin confirmación",
    status,
    instance: "/",
    timestamp: "",
  });
function element(value = "5.00", endpoint = "/write") {
  return (
    <RecordedAction
      storageKey={storage}
      endpoint={endpoint}
      recovery="/recover"
      input={{ amount: value }}
      review={<p>Revisando {value}</p>}
      saved={saved}
    >
      <label>
        Importe
        <input defaultValue={value} />
      </label>
    </RecordedAction>
  );
}
beforeEach(() => {
  vi.clearAllMocks();
  sessionStorage.clear();
});
describe("Operaciones documentadas", () => {
  it("congela el contenido revisado y no duplica un doble clic", async () => {
    vi.mocked(client.post).mockResolvedValue({ data: result });
    const ui = render(element());
    const user = userEvent.setup();
    await user.click(screen.getByRole("button", { name: "Revisar operación" }));
    ui.rerender(element("99.00", "/different"));
    expect(screen.getByText("Revisando 5.00")).toBeVisible();
    await user.dblClick(
      screen.getByRole("button", { name: "Confirmar y guardar" }),
    );
    expect(client.post).toHaveBeenCalledTimes(1);
    expect(client.post).toHaveBeenCalledWith(
      "/write",
      expect.objectContaining({
        amount: "5.00",
        operationId: expect.any(String),
      }),
      expect.any(Object),
    );
    expect(saved).toHaveBeenCalledWith(result);
    expect(sessionStorage.getItem(storage)).toBeNull();
  });
  it("recupera una respuesta perdida después de recargar sin repetir la escritura", async () => {
    vi.mocked(client.post).mockRejectedValue(failure(500));
    const ui = render(element());
    const user = userEvent.setup();
    await user.click(screen.getByRole("button", { name: "Revisar operación" }));
    await user.click(
      screen.getByRole("button", { name: "Confirmar y guardar" }),
    );
    await screen.findByRole("button", { name: "Comprobar resultado" });
    const operation = sessionStorage.getItem(storage);
    expect(operation).toBeTruthy();
    ui.unmount();
    render(element());
    vi.mocked(client.get).mockResolvedValue({
      data: { ...result, key: operation },
    });
    await user.click(
      screen.getByRole("button", { name: "Comprobar resultado" }),
    );
    await waitFor(() => expect(saved).toHaveBeenCalledTimes(1));
    expect(client.get).toHaveBeenCalledWith(`/recover/${operation}`);
    expect(client.post).toHaveBeenCalledTimes(1);
  });
  it("conserva la identificación aunque la consulta todavía no encuentre la operación", async () => {
    sessionStorage.setItem(storage, key);
    vi.mocked(client.get).mockRejectedValue(failure(404));
    vi.mocked(client.post).mockResolvedValue({ data: result });
    render(element());
    const user = userEvent.setup();
    await user.click(
      screen.getByRole("button", { name: "Comprobar resultado" }),
    );
    await user.click(
      await screen.findByRole("button", { name: "Revisar operación" }),
    );
    await user.click(
      screen.getByRole("button", { name: "Confirmar y guardar" }),
    );
    expect(client.post).toHaveBeenCalledWith(
      "/write",
      { amount: "5.00", operationId: key },
      expect.any(Object),
    );
  });
});
