import { amount } from "../../shared/exact";
export const normalize = (value: string) => value.trim().replace(",", ".");
const scale = 1000000n;
export function micros(value: string): bigint {
  const normalized = normalize(value);
  if (!/^\d{1,10}(\.\d{1,6})?$/.test(normalized))
    throw new Error("Revisa cantidades y precios, con hasta seis decimales.");
  const [whole, fraction = ""] = normalized.split(".");
  return BigInt(whole) * scale + BigInt(fraction.padEnd(6, "0"));
}
export function purchasedQuantity(quantity: string, factor: string): string {
  const value = (micros(quantity) * micros(factor) + scale / 2n) / scale;
  return `${value / scale}.${(value % scale).toString().padStart(6, "0")}`;
}
export function lineCents(quantity: string, price: string): bigint {
  const denominator = 10000000000n;
  return (micros(quantity) * micros(price) + denominator / 2n) / denominator;
}
export const lineTotal = (quantity: string, price: string) =>
  amount(lineCents(quantity, price));
export const displayQuantity = (v: string) =>
  v
    .replace(/(\.\d*?)0+$/, "$1")
    .replace(/\.$/, "")
    .replace(".", ",");
