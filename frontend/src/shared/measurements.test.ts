import { describe, it, expect } from "vitest";
import {
  convertMeasurement,
  packageMeasurement,
  approximateConversion,
  inventoryMeasurement,
} from "./measurements";
describe("Conversiones exactas de ingredientes", () => {
  it("convierte gramos y kilos sin residuos binarios", () => {
    expect(convertMeasurement("60", "g", "kg")).toBe("0.06");
    expect(convertMeasurement("100", "g", "kg")).toBe("0.1");
    expect(convertMeasurement("0,06", "kg", "g")).toBe("60");
    expect(convertMeasurement("1", "mg", "kg")).toBe("0.000001");
  });
  it("convierte volumen y docenas conservando la dimensión", () => {
    expect(convertMeasurement("30", "ml", "L")).toBe("0.03");
    expect(convertMeasurement("2,5", "L", "ml")).toBe("2500");
    expect(convertMeasurement("2", "doc", "u")).toBe("24");
    expect(() => convertMeasurement("1", "kg", "L")).toThrow(/mismo tipo/);
  });
  it("no redondea silenciosamente lo que irá al inventario", () => {
    expect(() => convertMeasurement("0.1", "mg", "kg")).toThrow(
      /seis decimales/,
    );
    expect(() => convertMeasurement("1", "u", "doc")).toThrow(/seis decimales/);
    expect(convertMeasurement("0.1", "mg", "kg", false)).toBe("0.0000001");
    expect(approximateConversion("0.1", "mg", "kg")).toBe(false);
    expect(convertMeasurement("1", "u", "doc", false)).toBe("0.083333333333");
    expect(approximateConversion("1", "u", "doc")).toBe(true);
  });
  it("rechaza entradas ambiguas y conserva ceros e identificadores de unidades", () => {
    for (const v of ["1e3", "-1", "1.234.5", "1,2,3", ""])
      expect(() => convertMeasurement(v, "g", "kg")).toThrow();
    expect(convertMeasurement("0", "kg", "g")).toBe("0");
    expect(convertMeasurement("10", "paq", "paq")).toBe("10");
    expect(() => inventoryMeasurement("10000000000")).toThrow();
  });
  it("calcula el contenido real de sacos sin asumir pesos comerciales", () => {
    expect(packageMeasurement("2", "50")).toBe("100");
    expect(packageMeasurement("1,5", "10")).toBe("15");
    expect(packageMeasurement("0.1", "0.1")).toBe("0.01");
  });
});
