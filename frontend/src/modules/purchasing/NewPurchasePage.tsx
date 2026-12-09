import { ConversionCalculator } from "../../shared/ui/ConversionCalculator";
import { MeasuredQuantity } from "../../shared/ui/MeasuredQuantity";
import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import client, { ApiError } from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { ErrorNotice, Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import { amount, bolivianos, cents } from "../../shared/exact";
import { IngredientChoice, IngredientPicker } from "../inventory";
import type { PackageData } from "../inventory";
import { usePurchaseScope } from "./PurchaseLayout";
import { purchaseApi } from "./api";
import { PurchaseInput, PurchaseReceipt } from "./types";
import { displayQuantity, micros, normalize } from "./exact";

function today() {
  const parts = new Intl.DateTimeFormat("en", {
    timeZone: "America/La_Paz",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(new Date());
  return ["year", "month", "day"]
    .map((key) => parts.find((p) => p.type === key)!.value)
    .join("-");
}
function remembered(key: string) {
  try {
    const value = sessionStorage.getItem(key);
    return value &&
      /^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/.test(
        value,
      )
      ? value
      : null;
  } catch {
    return null;
  }
}
function Form({ initial }: { initial: IngredientChoice | null }) {
  const { branch, user } = usePurchaseScope();
  const navigate = useNavigate();
  const storageKey = `spiedo:compra:${user}:${branch}`;
  const operation = useRef(remembered(storageKey) ?? crypto.randomUUID());
  const [recovery, setRecovery] = useState(Boolean(remembered(storageKey)));
  const [checked, setChecked] = useState(!remembered(storageKey));
  const [ingredient, setIngredient] = useState<IngredientChoice | null>(
    initial,
  );
  const [quantity, setQuantity] = useState("");
  const [priceTotal, setPriceTotal] = useState("");
  const packagesLoad = useCallback(
    async () =>
      ingredient
        ? (
            await client.get<PackageData>(
              `/api/v1/ingredients/${branch}/${ingredient.id}/presentations`,
            )
          ).data
        : null,
    [branch, ingredient],
  );
  const packages = useResource(`${branch}|${ingredient?.id}`, packagesLoad);
  const [document, setDocument] = useState("");
  const [date, setDate] = useState(today);
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [review, setReview] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const lock = useRef(false);
  const prepared = useRef<PurchaseInput | null>(null);
  let total: string | null = null;
  try {
    total = amount(cents(normalize(priceTotal)));
  } catch {
    /* se informa al revisar */
  }
  const noStock = ingredient?.stockControl === "SIN_CONTROL";
  const basePack = packages.data?.items.find(
    (p) => p.unit === packages.data?.baseUnit && micros(p.factor) === 1000000n,
  );
  function success(receipt: PurchaseReceipt) {
    sessionStorage.removeItem(storageKey);
    navigate(`/compras/${receipt.id}`, { replace: true });
  }
  async function check() {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      success(await purchaseApi.operation(branch, operation.current));
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) setChecked(true);
      setError(
        e instanceof ApiError && e.status === 404
          ? "Todavía no aparece confirmada. Completa esta misma compra; conservará su identificación para evitar duplicados."
          : message(e),
      );
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current || !checked) return;
    setError("");
    if (!review) {
      try {
        if (
          !ingredient ||
          !basePack ||
          total === null ||
          micros(quantity) <= 0n
        )
          throw new Error(
            "Elige un ingrediente y completa la cantidad y el precio total.",
          );
        prepared.current = {
          operationId: operation.current,
          document: document.trim() || null,
          date,
          notes: notes.trim() || null,
          lines: [
            {
              ingredientId: ingredient.id,
              presentationId: basePack.id,
              quantity: normalize(quantity),
              lineTotal: total,
              factor: basePack.factor,
            },
          ],
        };
        setReview(true);
      } catch (e) {
        setError(
          e instanceof Error ? e.message : "Revisa cantidades y precios.",
        );
      }
      return;
    }
    if (!prepared.current) return;
    try {
      sessionStorage.setItem(storageKey, operation.current);
    } catch {
      setError(
        "El navegador no permite conservar la identificación de la compra. Habilita el almacenamiento de esta página antes de registrar.",
      );
      return;
    }
    lock.current = true;
    setBusy(true);
    try {
      success(await purchaseApi.receive(branch, prepared.current));
    } catch (e) {
      try {
        success(await purchaseApi.operation(branch, operation.current));
      } catch (lookup) {
        if (
          e instanceof ApiError &&
          [400, 403, 409].includes(e.status) &&
          lookup instanceof ApiError &&
          lookup.status === 404
        ) {
          setReview(false);
          setUncertain(false);
          setError(message(e));
        } else {
          setRecovery(true);
          setUncertain(true);
          setError(
            "No pudimos confirmar el resultado. Comprueba la compra o reintenta esta misma operación antes de registrar otra.",
          );
        }
      }
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <>
      <h1>Registrar llegada de insumos</h1>
      <p className="muted">
        Elige el ingrediente, anota cuánto llegó y el precio total de esa
        cantidad. Su control determina si suma existencias. El dinero se
        descontará del resumen cuando registres su pago.
      </p>
      <ConversionCalculator />
      {recovery && (
        <section className="purchase-card">
          <h2>Comprobar compra pendiente</h2>
          <p>
            Conservamos su identificación, sin guardar los detalles de la compra
            en el navegador.
          </p>
          <button
            className="button button-outline"
            disabled={busy}
            onClick={() => void check()}
          >
            Comprobar compra
          </button>
        </section>
      )}
      <form onSubmit={(e) => void submit(e)}>
        <fieldset
          disabled={busy || review || !checked}
          className="purchase-fields"
        >
          <legend className="sr-only">Datos de la compra</legend>
          <section className="purchase-card">
            <h2>1. Datos de la compra</h2>
            <div className="purchase-columns">
              <div className="field">
                <label htmlFor="purchase-document">
                  Número del comprobante (opcional)
                </label>
                <input
                  id="purchase-document"
                  maxLength={100}
                  value={document}
                  onChange={(e) => setDocument(e.target.value)}
                />
                <p className="field-help">
                  Si no te dieron uno, se guardará una referencia interna.
                </p>
              </div>
              <div className="field">
                <label htmlFor="purchase-date">Fecha del comprobante</label>
                <input
                  id="purchase-date"
                  type="date"
                  required
                  min="2000-01-01"
                  max={today()}
                  value={date}
                  onChange={(e) => setDate(e.target.value)}
                />
              </div>
            </div>
          </section>
          <section className="purchase-card">
            <h2>2. Lo que llegó</h2>
            <IngredientPicker
              branch={branch}
              selected={ingredient}
              select={(next) => {
                setIngredient(next);
                setQuantity("");
                setPriceTotal("");
                setError("");
              }}
              creationLabel="Crear ingrediente o bebida"
            />
            {ingredient && (
              <>
                <div className="purchase-columns">
                  <MeasuredQuantity
                    key={ingredient.id}
                    id="purchase-quantity"
                    label={`Cantidad recibida de ${ingredient.name}`}
                    unit={ingredient.unit}
                    value={quantity}
                    onChange={setQuantity}
                  />
                  <div className="field">
                    <label htmlFor="purchase-total">
                      Precio total de esta llegada (Bs)
                    </label>
                    <input
                      id="purchase-total"
                      required
                      inputMode="decimal"
                      maxLength={13}
                      placeholder="Ej.: 160,00"
                      value={priceTotal}
                      onChange={(e) => setPriceTotal(e.target.value)}
                      aria-describedby="purchase-total-help"
                    />
                    <p id="purchase-total-help" className="field-help">
                      Escribe cuánto costó toda la cantidad recibida. El pago se
                      registra por separado en Pagos y movimientos de caja.
                    </p>
                  </div>
                </div>
                {quantity && (
                  <p className="purchase-entry">
                    {noStock ? "Se registrarán" : "Entrarán"}{" "}
                    {displayQuantity(quantity)} {ingredient.unit}{" "}
                    {noStock ? "sin cambiar existencias." : "al inventario."}
                  </p>
                )}
                {total !== null && (
                  <p className="purchase-total">Total: {bolivianos(total)}</p>
                )}
                {!packages.data ? (
                  <Pending error={packages.error} retry={packages.reload} />
                ) : !basePack ? (
                  <p role="alert" className="notice notice-error">
                    Falta la unidad base de este ingrediente. Revisa su
                    configuración antes de registrar la llegada.
                  </p>
                ) : null}
              </>
            )}
          </section>
          <div className="field">
            <label htmlFor="purchase-notes">Observaciones (opcional)</label>
            <textarea
              id="purchase-notes"
              rows={2}
              maxLength={1000}
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
            />
          </div>
        </fieldset>
        <ErrorNotice error={error} />
        {ingredient && (
          <p className="notice">
            {noStock
              ? "Este ingrediente está sin control de existencias: registraremos la compra y su importe, sin sumar stock."
              : ingredient.stockControl === "MANUAL"
                ? "Control manual: la llegada suma existencias; las ventas no las descuentan. Actualiza por consumo general o conteo."
                : "Control automático: la llegada suma existencias; las ventas descuentan lo indicado en su receta o vínculo."}
          </p>
        )}
        {review && (
          <section className="notice" aria-label="Revisión de la compra">
            <h2>Comprueba antes de registrar la llegada</h2>
            <p>
              {ingredient?.name} · {displayQuantity(quantity)}{" "}
              {ingredient?.unit} ·{" "}
              {total === null ? "Revisa el importe" : bolivianos(total)}
            </p>
            <p>
              {ingredient?.stockControl === "SIN_CONTROL"
                ? "Se registrará la compra sin modificar existencias y el precio"
                : "Se sumará esta cantidad al inventario y se registrará el precio"}
              total en Compras de insumos. La llegada no registra un pago ni
              retira dinero de caja. Una compra recibida conserva su historial.
            </p>
          </section>
        )}
        <div className="purchase-actions">
          <button
            className="button button-primary"
            disabled={busy || !checked || !ingredient || !basePack}
          >
            {busy
              ? "Registrando…"
              : review
                ? uncertain
                  ? "Reintentar misma compra"
                  : "Confirmar llegada"
                : "Revisar compra"}
          </button>
          {review && (
            <button
              type="button"
              className="button button-outline"
              disabled={busy || uncertain}
              onClick={() => setReview(false)}
            >
              Volver a corregir
            </button>
          )}
          <Link className="button button-quiet" to="/compras">
            Ver historial de compras
          </Link>
        </div>
      </form>
    </>
  );
}
export function NewPurchasePage() {
  const { branch } = usePurchaseScope();
  const [params] = useSearchParams();
  const id = params.get("insumo");
  const load = useCallback(
    async () =>
      id
        ? (
            await client.get<IngredientChoice>(
              `/api/v1/ingredients/${branch}/${id}`,
            )
          ).data
        : null,
    [branch, id],
  );
  const { data, error, reload } = useResource(`${branch}|${id}`, load);
  if (data === undefined) return <Pending error={error} retry={reload} />;
  return <Form key={`${branch}|${id}`} initial={data} />;
}
