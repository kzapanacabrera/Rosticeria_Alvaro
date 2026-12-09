import { describe, expect, it } from "vitest";
import { lineTotal, micros, purchasedQuantity } from "./exact";

describe("Conversión y precios de compras", () => {
  it("convierte presentaciones a la unidad del inventario sin coma flotante", () => {
    expect(purchasedQuantity("2", "12")).toBe("24.000000");
    expect(purchasedQuantity("0,5", "50")).toBe("25.000000");
    expect(purchasedQuantity("0.000001", "1")).toBe("0.000001");
  });
  it("redondea una vez por línea a centavos como NUMERIC de PostgreSQL", () => {
    expect(lineTotal("1", "0.005")).toBe("0.01");
    expect(lineTotal("1", "0.004999")).toBe("0.00");
    expect(lineTotal("3", "19.999999")).toBe("60.00");
  });
  it("conserva precisión en cantidades grandes y precios de seis decimales", () => {
    expect(lineTotal("9999999999", "0.000001")).toBe("10000.00");
    expect(micros("1,250001")).toBe(1250001n);
  });
  it("rechaza negativos, expresiones y decimales que no caben en la base", () => {
    for (const value of ["-1", "1e3", "0.0000001", "NaN", "", "1.2.3"])
      expect(() => micros(value)).toThrow();
  });
});
