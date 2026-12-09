import { describe, it, expect, vi } from "vitest";
import client from "../../api/client";
import { productOptionsApi } from "./options";
vi.mock("../../api/client", () => ({ default: { request: vi.fn() } }));
vi.mock("../../api/csrf", () => ({
  csrfHeaders: vi.fn().mockResolvedValue({ "X-CSRF-TOKEN": "test" }),
}));
describe("Opciones de acompañamiento", () => {
  it("envía la cantidad de sustitución y los identificadores exactos", async () => {
    vi.mocked(client.request).mockResolvedValue({
      data: { id: "9007199254740993", name: "Pollo", options: [] },
    });
    await productOptionsApi.save("1", "9007199254740993", {
      name: "Fideo",
      kind: "SUSTITUIR",
      exclusiveGroup: null,
      ingredientId: "9007199254740994",
      replacedIngredientId: "9007199254740995",
      groupId: "9007199254740996",
      quantity: "0.10",
    });
    expect(client.request).toHaveBeenCalledWith(
      expect.objectContaining({
        method: "POST",
        data: expect.objectContaining({
          quantity: "0.10",
          groupId: "9007199254740996",
          replacedIngredientId: "9007199254740995",
          ingredientId: "9007199254740994",
        }),
      }),
    );
  });
});
