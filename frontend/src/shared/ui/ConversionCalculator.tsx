import { useId, useRef, useState } from "react";
import { Calculator, X } from "lucide-react";
import {
  approximateConversion,
  convertMeasurement,
  measureUnits,
  packageMeasurement,
  showMeasurement,
} from "../measurements";
import "./measurements.css";
function CalculatorBody() {
  const id = useId();
  const [kind, setKind] = useState("weight"),
    [value, setValue] = useState("1"),
    [from, setFrom] = useState("kg"),
    [to, setTo] = useState("g"),
    [content, setContent] = useState("50");
  const units = measureUnits.filter((u) => u.family === kind);
  let result = "",
    error = "",
    approximate = false;
  try {
    if (value.trim())
      if (kind === "packages") result = packageMeasurement(value, content);
      else {
        result = convertMeasurement(value, from, to, false);
        approximate = approximateConversion(value, from, to);
      }
  } catch (e) {
    error = e instanceof Error ? e.message : "Revisa las cantidades.";
  }
  const unit = kind === "packages" ? from : to;
  function type(next: string) {
    setKind(next);
    if (next === "weight") {
      setFrom("kg");
      setTo("g");
    }
    if (next === "volume") {
      setFrom("L");
      setTo("ml");
    }
    if (next === "count") {
      setFrom("doc");
      setTo("u");
    }
    if (next === "packages") setFrom("kg");
  }
  return (
    <>
      <div className="field">
        <label htmlFor={`${id}-kind`}>¿Qué quieres convertir?</label>
        <select
          id={`${id}-kind`}
          value={kind}
          onChange={(e) => type(e.target.value)}
        >
          <option value="weight">Peso</option>
          <option value="volume">Volumen</option>
          <option value="count">Unidades y docenas</option>
          <option value="packages">Contenido de sacos o cajas</option>
        </select>
      </div>
      <div className="measure-fields">
        <div className="field">
          <label htmlFor={`${id}-amount`}>
            {kind === "packages"
              ? "Cantidad de sacos o cajas"
              : "Cantidad a convertir"}
          </label>
          <input
            id={`${id}-amount`}
            inputMode="decimal"
            maxLength={24}
            value={value}
            onChange={(e) => setValue(e.target.value)}
          />
        </div>
        {kind === "packages" ? (
          <>
            <div className="field">
              <label htmlFor={`${id}-content`}>
                Contenido de cada saco o caja
              </label>
              <input
                id={`${id}-content`}
                inputMode="decimal"
                maxLength={24}
                value={content}
                onChange={(e) => setContent(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor={`${id}-base`}>Unidad del contenido</label>
              <select
                id={`${id}-base`}
                value={from}
                onChange={(e) => setFrom(e.target.value)}
              >
                <option value="kg">kg</option>
                <option value="L">L</option>
                <option value="u">Unidades</option>
              </select>
            </div>
          </>
        ) : (
          <>
            <div className="field">
              <label htmlFor={`${id}-from`}>De</label>
              <select
                id={`${id}-from`}
                value={from}
                onChange={(e) => setFrom(e.target.value)}
              >
                {units.map((u) => (
                  <option key={u.key} value={u.key}>
                    {u.label} ({u.symbol})
                  </option>
                ))}
              </select>
            </div>
            <div className="field">
              <label htmlFor={`${id}-to`}>A</label>
              <select
                id={`${id}-to`}
                value={to}
                onChange={(e) => setTo(e.target.value)}
              >
                {units.map((u) => (
                  <option key={u.key} value={u.key}>
                    {u.label} ({u.symbol})
                  </option>
                ))}
              </select>
            </div>
          </>
        )}
      </div>
      {error ? (
        <p className="measure-error" role="alert">
          {error}
        </p>
      ) : (
        result && (
          <p className="conversion-result" role="status">
            {approximate ? "≈ " : ""}
            {showMeasurement(result)} {unit}
          </p>
        )
      )}
      {approximate && (
        <p className="field-help">
          Resultado aproximado. Revisa la cantidad antes de registrarla; el
          inventario conserva hasta seis decimales.
        </p>
      )}
      <p className="field-help">
        Esta calculadora no registra compras ni cambia existencias.
        {kind === "packages"
          ? " Usa el contenido real de la bolsa o caja; un saco o quintal no tiene un peso único."
          : " El peso y el volumen se calculan por separado."}
      </p>
    </>
  );
}
export function ConversionCalculator() {
  const [open, setOpen] = useState(false);
  const id = useId();
  const trigger = useRef<HTMLButtonElement>(null);
  function close() {
    setOpen(false);
    trigger.current?.focus();
  }
  return (
    <div className="conversion-tool">
      <button
        type="button"
        ref={trigger}
        className="button button-outline"
        aria-expanded={open}
        aria-controls={open ? `${id}-panel` : undefined}
        onClick={() => setOpen((v) => !v)}
      >
        <Calculator aria-hidden="true" />
        Calculadora de conversión
      </button>
      {open && (
        <section
          id={`${id}-panel`}
          className="conversion-panel"
          aria-label="Calculadora de conversión"
          onKeyDown={(e) => {
            if (e.key === "Escape") {
              e.preventDefault();
              e.stopPropagation();
              close();
            }
            if (
              e.key === "Enter" &&
              (e.target instanceof HTMLInputElement ||
                e.target instanceof HTMLSelectElement)
            )
              e.preventDefault();
          }}
        >
          <div className="conversion-heading">
            <h2>Conversión rápida</h2>
            <button
              type="button"
              className="button button-quiet"
              onClick={close}
            >
              <X aria-hidden="true" />
              Cerrar calculadora
            </button>
          </div>
          <CalculatorBody />
        </section>
      )}
    </div>
  );
}
