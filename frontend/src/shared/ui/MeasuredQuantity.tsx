import { useState } from "react";
import {
  compatibleMeasures,
  convertMeasurement,
  inventoryMeasurement,
  measureUnit,
  showMeasurement,
} from "../measurements";
import "./measurements.css";
interface Props {
  id: string;
  label: string;
  value: string;
  unit: string;
  onChange: (value: string) => void;
  quickPortions?: boolean;
  required?: boolean;
}
export function MeasuredQuantity({
  id,
  label,
  value,
  unit,
  onChange,
  quickPortions = false,
  required = true,
}: Props) {
  const [selected, setSelected] = useState(unit),
    [draft, setDraft] = useState<{
      text: string;
      base: string;
      error: string;
    } | null>(null);
  const choices = compatibleMeasures(unit);
  const chosen = choices.find((u) => u.key === selected) ?? measureUnit(unit);
  let displayed = value,
    error = draft?.base === value ? draft.error : "";
  try {
    displayed =
      draft?.base === value
        ? draft.text
        : value
          ? convertMeasurement(value, unit, chosen.key)
          : "";
  } catch {
    error = "Revisa la cantidad.";
  }
  function edit(text: string) {
    let base = "",
      problem = "";
    if (text.trim())
      try {
        base = inventoryMeasurement(convertMeasurement(text, chosen.key, unit));
      } catch (e) {
        problem = e instanceof Error ? e.message : "Revisa la cantidad.";
      }
    setDraft({ text, base, error: problem });
    onChange(base);
  }
  return (
    <div className="measured-quantity">
      <div className="measure-fields">
        <div className="field">
          <label htmlFor={id}>
            {label} ({chosen.symbol})
          </label>
          <input
            id={id}
            required={required}
            inputMode="decimal"
            maxLength={24}
            value={displayed}
            onChange={(e) => edit(e.target.value)}
            aria-invalid={Boolean(error)}
            aria-describedby={`${id}-help`}
          />
        </div>
        {choices.length > 1 && (
          <div className="field">
            <label htmlFor={`${id}-unit`}>Unidad</label>
            <select
              id={`${id}-unit`}
              aria-label={`Unidad para ${label.toLocaleLowerCase("es")}`}
              value={chosen.key}
              onChange={(e) => {
                try {
                  if (value) convertMeasurement(value, unit, e.target.value);
                  setSelected(e.target.value);
                  setDraft(null);
                } catch {
                  setDraft({
                    text: displayed,
                    base: value,
                    error:
                      "No se cambió la unidad: esta cantidad necesita más de seis decimales en la unidad elegida.",
                  });
                }
              }}
            >
              {choices.map((u) => (
                <option value={u.key} key={u.key}>
                  {u.label} ({u.symbol})
                </option>
              ))}
            </select>
          </div>
        )}
      </div>
      <p id={`${id}-help`} className={error ? "measure-error" : "field-help"}>
        {error ||
          (!value
            ? `Se guardará en ${unit}, la unidad de tu inventario.`
            : `Equivale a ${showMeasurement(value)} ${unit} en inventario.`)}
      </p>
      {quickPortions && unit === "kg" && (
        <div className="quantity-presets">
          {["60", "100"].map((q) => (
            <button
              type="button"
              className="button button-outline"
              key={q}
              onClick={() => {
                const base = convertMeasurement(q, "g", unit);
                setSelected("g");
                setDraft({ text: q, base, error: "" });
                onChange(base);
              }}
            >
              {q} g
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
