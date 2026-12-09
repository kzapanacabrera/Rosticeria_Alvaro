import { describe, expect, it, vi } from "vitest";
import { loadAllChunks, loadAllPages } from "./loadAllPages";
describe("Opciones de todas las páginas", () => {
  it("incluye registros posteriores a la primera página sin transformar sus identificadores", async () => {
    const load = vi.fn(async (page: number) => ({
      page,
      size: 2,
      total: "3",
      items:
        page === 0
          ? ["9007199254740993", "9007199254740994"]
          : ["9007199254740995"],
    }));
    expect(await loadAllPages(load)).toEqual([
      "9007199254740993",
      "9007199254740994",
      "9007199254740995",
    ]);
    expect(load).toHaveBeenCalledTimes(2);
  });
  it("un fallo de una página impide presentar una lista parcial como completa", async () => {
    const load = vi.fn(async (page: number) => {
      if (page) throw new Error("Sin conexión");
      return { page, size: 1, total: "2", items: ["uno"] };
    });
    await expect(loadAllPages(load)).rejects.toThrow("Sin conexión");
  });
  it("una página vacía inesperada no causa un bucle ni oculta datos", async () => {
    await expect(
      loadAllPages(async (page) => ({
        page,
        size: 1,
        total: "2",
        items: page ? [] : ["uno"],
      })),
    ).rejects.toThrow("La lista cambió");
  });
  it("recorre respuestas sin total hasta la última página", async () => {
    const load = vi.fn(async (page: number) =>
      page === 0 ? ["uno", "dos"] : ["tres"],
    );
    expect(await loadAllChunks(load, 2)).toEqual(["uno", "dos", "tres"]);
    expect(load).toHaveBeenCalledTimes(2);
  });
  it("rechaza un servidor que ignora la página sin repetir peticiones indefinidamente", async () => {
    const load = vi.fn(async () => ["uno", "dos"]);
    await expect(loadAllChunks(load, 2)).rejects.toThrow(
      "No pudimos completar la lista",
    );
    expect(load).toHaveBeenCalledTimes(2);
  });
});
