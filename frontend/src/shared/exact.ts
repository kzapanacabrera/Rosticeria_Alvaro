/** Importes de transporte exactos. Nunca convertir dinero a Number. */
export function cents(value: string): bigint {
  if (!/^\d{1,10}(\.\d{1,2})?$/.test(value))
    throw new Error("Importe inválido");
  const [whole, fraction = ""] = value.split(".");
  return BigInt(whole) * 100n + BigInt(fraction.padEnd(2, "0"));
}
export function amount(value: bigint): string {
  const negative = value < 0n;
  const absolute = negative ? -value : value;
  return `${negative ? "-" : ""}${absolute / 100n}.${(absolute % 100n).toString().padStart(2, "0")}`;
}
export function bolivianos(value: string): string {
  const [whole, fraction = ""] = value.split(".");
  return `Bs ${whole.replace(/\B(?=(\d{3})+(?!\d))/g, ".")},${fraction.padEnd(2, "0").slice(0, 2)}`;
}
/** Presentación de cantidades sin ceros de almacenamiento ni cálculo aproximado. */
export function displayQuantity(value: string): string {
  return value
    .replace(/(\.\d*?)0+$/, "$1")
    .replace(/\.$/, "")
    .replace(".", ",");
}
