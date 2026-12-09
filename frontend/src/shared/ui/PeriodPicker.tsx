import { FormEvent, useState } from "react";
import { CalendarDays } from "lucide-react";
import { Period, monthPeriod, presetPeriod, validPeriod } from "../periods";
import "./PeriodPicker.css";

export function PeriodPicker({
  value,
  onChange,
}: {
  value: Period;
  onChange: (value: Period) => void;
}) {
  const [draft, setDraft] = useState(value),
    [error, setError] = useState("");
  function apply(period: Period) {
    if (!validPeriod(period)) {
      setError(
        "Revisa las fechas: desde debe ser anterior o igual a hasta, con un máximo de 366 días.",
      );
      return;
    }
    setError("");
    setDraft(period);
    onChange(period);
  }
  function submit(e: FormEvent) {
    e.preventDefault();
    apply(draft);
  }
  return (
    <section className="period-picker" aria-label="Elegir período">
      <div className="period-presets">
        {(
          [
            ["today", "Hoy"],
            ["yesterday", "Ayer"],
            ["week", "Esta semana"],
            ["month", "Este mes"],
          ] as const
        ).map(([key, label]) => {
          const period = presetPeriod(key);
          return (
            <button
              key={key}
              type="button"
              className="button button-outline"
              aria-pressed={
                value.from === period.from && value.to === period.to
              }
              onClick={() => apply(period)}
            >
              {label}
            </button>
          );
        })}
        <label className="period-month">
          Mes completo
          <input
            type="month"
            aria-label="Elegir mes completo"
            value={value.from.slice(0, 7)}
            onChange={(e) => {
              if (e.target.value) apply(monthPeriod(e.target.value));
            }}
          />
        </label>
      </div>
      <form onSubmit={submit} className="period-custom">
        <div className="field">
          <label htmlFor="period-from">Desde</label>
          <input
            id="period-from"
            type="date"
            required
            value={draft.from}
            onChange={(e) => setDraft({ ...draft, from: e.target.value })}
          />
        </div>
        <div className="field">
          <label htmlFor="period-to">Hasta</label>
          <input
            id="period-to"
            type="date"
            required
            value={draft.to}
            onChange={(e) => setDraft({ ...draft, to: e.target.value })}
          />
        </div>
        <button type="submit" className="button button-primary">
          <CalendarDays aria-hidden="true" />
          Ver período
        </button>
      </form>
      {error && (
        <p className="notice notice-error" role="alert">
          {error}
        </p>
      )}
    </section>
  );
}
