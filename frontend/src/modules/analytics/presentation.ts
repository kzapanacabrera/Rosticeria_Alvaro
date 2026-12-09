import { amount } from "../../shared/exact";
import { Day } from "./types";
export function signedCents(value: string) {
  if (!/^-?\d+(\.\d{1,2})?$/.test(value))
    throw new Error("Importe de informe inválido");
  const negative = value.startsWith("-"),
    [whole, fraction = ""] = (negative ? value.slice(1) : value).split(".");
  const cents = BigInt(whole) * 100n + BigInt(fraction.padEnd(2, "0"));
  return negative ? -cents : cents;
}
export function quantity(value: string) {
  return value
    .replace(/(\.\d*?)0+$/, "$1")
    .replace(/\.$/, "")
    .replace(".", ",");
}
export function difference(
  current: string | null,
  previous: string | null,
): string {
  if (current === null || previous === null) return "Comparación pendiente";
  const a = signedCents(current),
    b = signedCents(previous),
    delta = a - b;
  if (delta === 0n) return "Sin cambio frente al período anterior";
  return `${delta > 0n ? "Más" : "Menos"} Bs ${amount(delta < 0n ? -delta : delta).replace(".", ",")} frente al período anterior`;
}
/** Solo convierte una proporción acotada a Number para el tamaño visual, nunca el dinero. */
export function barPercent(value: bigint, max: bigint) {
  return max === 0n
    ? 0
    : Number(((value < 0n ? -value : value) * 1000n) / max) / 10;
}
export function chartDays(days: Day[]) {
  const size = Math.max(1, Math.ceil(days.length / 14));
  const result: { from: string; to: string; value: bigint }[] = [];
  for (let i = 0; i < days.length; i += size) {
    const group = days.slice(i, i + size);
    result.push({
      from: group[0].date,
      to: group[group.length - 1].date,
      value: group.reduce((sum, d) => sum + signedCents(d.sales), 0n),
    });
  }
  return result;
}
