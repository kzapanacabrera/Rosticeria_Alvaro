export interface Period {
  from: string;
  to: string;
}
export function businessToday(now = new Date()): string {
  const parts = new Intl.DateTimeFormat("en", {
    timeZone: "America/La_Paz",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(now);
  return ["year", "month", "day"]
    .map((key) => parts.find((p) => p.type === key)!.value)
    .join("-");
}
export function shiftDay(date: string, days: number) {
  const d = new Date(`${date}T12:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}
export function presetPeriod(
  preset: "today" | "yesterday" | "week" | "month",
  today = businessToday(),
): Period {
  if (preset === "today") return { from: today, to: today };
  if (preset === "yesterday")
    return { from: shiftDay(today, -1), to: shiftDay(today, -1) };
  if (preset === "week") {
    const offset = (new Date(`${today}T12:00:00Z`).getUTCDay() + 6) % 7;
    return { from: shiftDay(today, -offset), to: shiftDay(today, 6 - offset) };
  }
  return monthPeriod(today.slice(0, 7));
}
export function monthPeriod(month: string): Period {
  const from = `${month}-01`,
    d = new Date(`${from}T12:00:00Z`);
  d.setUTCMonth(d.getUTCMonth() + 1, 0);
  return { from, to: d.toISOString().slice(0, 10) };
}
export function displayDate(value: string) {
  const [year, month, day] = value.split("-");
  return `${day}/${month}/${year}`;
}
export function validPeriod(value: Period) {
  if (
    !/^\d{4}-\d{2}-\d{2}$/.test(value.from) ||
    !/^\d{4}-\d{2}-\d{2}$/.test(value.to)
  )
    return false;
  const days =
    (Date.parse(`${value.to}T12:00:00Z`) -
      Date.parse(`${value.from}T12:00:00Z`)) /
      86400000 +
    1;
  return days >= 1 && days <= 366;
}
