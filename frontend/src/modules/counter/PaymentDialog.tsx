import { FormEvent, useEffect, useRef, useState } from "react";
import { Banknote, Printer } from "lucide-react";
import { amount, bolivianos, cents } from "../../shared/exact";
import { ErrorNotice } from "../../shared/ui/Feedback";
import { PaymentMethod, Quote, PaymentAllocation } from "./types";
import { CashQuickButtons } from "./CashQuickButtons";

export function PaymentDialog({
  quote,
  methods,
  busy,
  error,
  close,
  confirm,
}: {
  quote: Quote;
  methods: PaymentMethod[];
  busy: boolean;
  error: string;
  close: () => void;
  confirm: (payments: PaymentAllocation[]) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [methodId, setMethodId] = useState(methods[0]?.id ?? "");
  const [received, setReceived] = useState(quote.total.replace(".", ","));
  const [cashPart, setCashPart] = useState("");
  const [reference, setReference] = useState("");
  const [validation, setValidation] = useState("");
  const [customReceived, setCustomReceived] = useState(false);
  const cashMethod = methods.find((m) => m.group === "EFECTIVO"),
    qrMethod = methods.find((m) => m.group === "QR");
  const mixed = methodId === "MIXED";
  const method = methods.find((m) => m.id === methodId);
  const cash = mixed || method?.group === "EFECTIVO";
  const normalized = received.trim().replace(",", ".");
  const normalizedPart = cashPart.trim().replace(",", ".");
  let cashAmount = quote.total,
    qrAmount: string | null = null,
    change: string | null = null;
  try {
    if (mixed) {
      const part = cents(normalizedPart);
      const remaining = cents(quote.total) - part;
      if (part <= 0n || remaining <= 0n) throw new Error("Reparto incompleto");
      cashAmount = amount(part);
      qrAmount = amount(remaining);
    }
    if (cents(normalized) >= cents(cashAmount))
      change = amount(cents(normalized) - cents(cashAmount));
  } catch {
    /* Validación visible al enviar */
  }
  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    return () => element?.close();
  }, []);
  function submit(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    if (mixed && (!cashMethod || !qrMethod || qrAmount === null)) {
      setValidation(
        "Indica la parte en efectivo, mayor que cero y menor que el total. El resto se pagará por QR.",
      );
      return;
    }
    if ((cash && change === null) || (!mixed && !method)) {
      setValidation("El dinero recibido no alcanza. Revisa el importe.");
      return;
    }
    if ((mixed || !cash) && !reference.trim()) {
      setValidation("Escribe la referencia del pago que verificaste.");
      return;
    }
    setValidation("");
    if (mixed)
      confirm([
        {
          methodId: cashMethod!.id,
          amount: cashAmount,
          received: normalized,
          reference: null,
        },
        {
          methodId: qrMethod!.id,
          amount: qrAmount!,
          received: qrAmount!,
          reference: reference.trim(),
        },
      ]);
    else
      confirm([
        {
          methodId: method!.id,
          amount: quote.total,
          received: cash ? normalized : quote.total,
          reference: cash ? null : reference.trim(),
        },
      ]);
  }
  return (
    <dialog
      className="counter-panel counter-dialog"
      ref={dialog}
      aria-labelledby="payment-title"
      onCancel={(e) => {
        e.preventDefault();
        if (!busy) close();
      }}
    >
      <form onSubmit={submit}>
        <h2 id="payment-title">Cobrar el pedido</h2>
        <p className="counter-pay-total">{bolivianos(quote.total)}</p>
        <ul className="counter-pay-lines">
          {quote.lines.map((line) => (
            <li key={line.lineId ?? line.productId}>
              <span>
                {line.quantity} × {line.name}
                {!!line.options?.length && (
                  <small>{line.options.map((op) => op.name).join(" · ")}</small>
                )}
              </span>
              <strong>{bolivianos(line.total)}</strong>
            </li>
          ))}
        </ul>
        <fieldset disabled={busy} className="counter-fields">
          <legend className="sr-only">Datos del cobro</legend>
          <div className="field">
            <label htmlFor="payment-method">¿Cómo paga?</label>
            <select
              id="payment-method"
              autoFocus
              value={methodId}
              onChange={(e) => {
                setMethodId(e.target.value);
                setReceived(
                  e.target.value === "MIXED"
                    ? ""
                    : quote.total.replace(".", ","),
                );
                setCashPart("");
                setCustomReceived(false);
                setReference("");
                setValidation("");
              }}
            >
              {methods.map((m) => (
                <option key={m.id} value={m.id}>
                  {m.name}
                </option>
              ))}
              {cashMethod && qrMethod && (
                <option value="MIXED">Efectivo + QR</option>
              )}
            </select>
          </div>
          {mixed && (
            <div className="mixed-payment-split">
              <div className="field">
                <label htmlFor="cash-part">Parte en efectivo (Bs)</label>
                <input
                  id="cash-part"
                  required
                  inputMode="decimal"
                  maxLength={13}
                  value={cashPart}
                  onChange={(e) => {
                    setCashPart(e.target.value);
                    if (!customReceived) setReceived(e.target.value);
                  }}
                  placeholder="Ej.: 50,00"
                />
              </div>
              <div className="field">
                <label htmlFor="qr-part">Resto por QR (Bs)</label>
                <output
                  id="qr-part"
                  className="mixed-qr-amount"
                  aria-live="polite"
                >
                  {qrAmount === null
                    ? "Indica el efectivo"
                    : bolivianos(qrAmount)}
                </output>
              </div>
            </div>
          )}
          {cash && (
            <>
              <CashQuickButtons
                exact={
                  mixed
                    ? qrAmount === null
                      ? "0.00"
                      : cashAmount
                    : quote.total
                }
                disabled={busy || (mixed && qrAmount === null)}
                select={(value) => {
                  setReceived(value.replace(".", ","));
                  setCustomReceived(true);
                }}
              />
              <div className="field">
                <label htmlFor="counter-received">Dinero recibido (Bs)</label>
                <input
                  id="counter-received"
                  required
                  inputMode="decimal"
                  maxLength={13}
                  value={received}
                  onChange={(e) => {
                    setReceived(e.target.value);
                    setCustomReceived(true);
                  }}
                />
              </div>
              <p className="counter-change" aria-live="polite">
                <Banknote aria-hidden="true" />
                Vuelto:{" "}
                <strong>
                  {change === null ? "Revisa el importe" : bolivianos(change)}
                </strong>
              </p>
            </>
          )}
          {(mixed || !cash) && (
            <>
              <p className="notice">
                Comprueba que el pago llegó a la cuenta o al lector de tarjetas
                antes de finalizar.
              </p>
              <div className="field">
                <label htmlFor="counter-reference">
                  Referencia del pago confirmado
                </label>
                <input
                  id="counter-reference"
                  required
                  maxLength={120}
                  value={reference}
                  onChange={(e) => setReference(e.target.value)}
                  autoComplete="off"
                />
              </div>
            </>
          )}
          <ErrorNotice error={validation || error} />
          <div className="counter-actions">
            <button className="button button-primary counter-finish">
              <Printer aria-hidden="true" />
              {busy ? "Registrando venta…" : "Cobrar e imprimir ticket"}
            </button>
            <button
              type="button"
              className="button button-quiet"
              onClick={close}
            >
              Volver al pedido
            </button>
          </div>
        </fieldset>
      </form>
    </dialog>
  );
}
