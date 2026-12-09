/** Conversión racional exacta. Las cantidades de inventario conservan seis decimales. */
export interface MeasureUnit {
  key: string;
  label: string;
  symbol: string;
  family: string;
  factor: bigint;
}
export const measureUnits: MeasureUnit[] = [
  {
    key: "kg",
    label: "Kilogramos",
    symbol: "kg",
    family: "weight",
    factor: 1000000n,
  },
  { key: "g", label: "Gramos", symbol: "g", family: "weight", factor: 1000n },
  {
    key: "mg",
    label: "Miligramos",
    symbol: "mg",
    family: "weight",
    factor: 1n,
  },
  {
    key: "L",
    label: "Litros",
    symbol: "L",
    family: "volume",
    factor: 1000000n,
  },
  {
    key: "ml",
    label: "Mililitros",
    symbol: "ml",
    family: "volume",
    factor: 1000n,
  },
  { key: "u", label: "Unidades", symbol: "u", family: "count", factor: 1n },
  { key: "doc", label: "Docenas", symbol: "doc", family: "count", factor: 12n },
];
export function measureUnit(symbol: string): MeasureUnit {
  return (
    measureUnits.find(
      (u) => u.key.toLowerCase() === symbol.trim().toLowerCase(),
    ) ?? { key: symbol, label: symbol, symbol, family: symbol, factor: 1n }
  );
}
export function compatibleMeasures(symbol: string) {
  const base = measureUnit(symbol);
  const units = measureUnits.filter((u) => u.family === base.family);
  return units.length ? units : [base];
}
export function measurementMicros(value: string) {
  const normalized = value.trim().replace(",", ".");
  if (!/^\d{1,16}(\.\d{1,6})?$/.test(normalized))
    throw new Error("Escribe una cantidad válida con hasta seis decimales.");
  const [a, b = ""] = normalized.split(".");
  return BigInt(a) * 1000000n + BigInt(b.padEnd(6, "0"));
}
function decimal(value: bigint, places: number) {
  const scale = 10n ** BigInt(places);
  return (
    `${value / scale}.${(value % scale).toString().padStart(places, "0")}`.replace(
      /\.?0+$/,
      "",
    ) || "0"
  );
}
export function convertMeasurement(
  value: string,
  from: string,
  to: string,
  exact = true,
) {
  const a = measureUnit(from),
    b = measureUnit(to);
  if (a.family !== b.family)
    throw new Error("Elige unidades del mismo tipo: peso, volumen o unidades.");
  const numerator = measurementMicros(value) * a.factor;
  if (exact) {
    if (numerator % b.factor !== 0n)
      throw new Error(
        "Esta conversión necesita más de seis decimales. Revisa la cantidad antes de guardarla.",
      );
    return decimal(numerator / b.factor, 6);
  }
  const scaled = numerator * 1000000n,
    denominator = b.factor;
  return decimal((scaled + denominator / 2n) / denominator, 12);
}
export function inventoryMeasurement(value: string) {
  if (!/^\d{1,10}(\.\d{1,6})?$/.test(value))
    throw new Error(
      "La cantidad del inventario admite hasta diez enteros y seis decimales.",
    );
  return value;
}
export function packageMeasurement(count: string, content: string) {
  return decimal(measurementMicros(count) * measurementMicros(content), 12);
}
export const showMeasurement = (value: string) => value.replace(".", ",");

export function approximateConversion(value: string, from: string, to: string) {
  const a = measureUnit(from),
    b = measureUnit(to);
  return (measurementMicros(value) * a.factor * 1000000n) % b.factor !== 0n;
}
