import { describe, it, expect } from "vitest";
import { barPercent, chartDays, difference } from "./presentation";
import {
  businessToday,
  monthPeriod,
  presetPeriod,
  validPeriod,
} from "../../shared/periods";
describe("Fechas y presentación exacta de informes", () => {
  it("respeta el día de Bolivia junto a medianoche y calcula semana y mes completos", () => {
    expect(businessToday(new Date("2026-11-02T03:59:59Z"))).toBe("2026-11-01");
    expect(presetPeriod("week", "2026-11-01")).toEqual({
      from: "2026-10-26",
      to: "2026-11-01",
    });
    expect(monthPeriod("2024-02")).toEqual({
      from: "2024-02-01",
      to: "2024-02-29",
    });
    expect(validPeriod({ from: "2026-11-02", to: "2026-11-01" })).toBe(false);
  });
  it("agrupa sin perder centavos y presenta resultados negativos sin porcentajes engañosos", () => {
    const rows = Array.from({ length: 31 }, (_, i) => ({
      date: `2026-10-${String(i + 1).padStart(2, "0")}`,
      sales: "0.01",
      purchases: "0.00",
      expenses: "0.00",
    }));
    const grouped = chartDays(rows);
    expect(grouped.length).toBeLessThanOrEqual(14);
    expect(grouped.reduce((sum, d) => sum + d.value, 0n)).toBe(31n);
    expect(barPercent(-150n, 300n)).toBe(50);
    expect(difference("-0.01", "0.00")).toContain("Menos Bs 0,01");
    expect(difference(null, "0.00")).toBe("Comparación pendiente");
  });
});
