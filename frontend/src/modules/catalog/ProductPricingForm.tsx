import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useCatalog } from "./CatalogLayout";
import { useResource } from "../../shared/hooks/useResource";
import { ErrorNotice, Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import { pricingApi, ProductPricing } from "./pricing";
import { Product } from "./types";
import { cents } from "../../shared/exact";
function Editor({
  product,
  initial,
}: {
  product: Product;
  initial: ProductPricing;
}) {
  const { branchId, branchName } = useCatalog(),
    navigate = useNavigate(),
    lock = useRef(false);
  const [form, setForm] = useState(initial),
    [quick, setQuick] = useState(initial.quickPrices.join("; ")),
    [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const decimal = (v: string) => v.trim().replace(",", ".");
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    setError("");
    try {
      const values = form.variable
        ? quick.split(";").map(decimal).filter(Boolean)
        : [];
      [
        form.variable ? (form.minimum ?? "") : form.price,
        ...(form.variable ? [form.maximum ?? "", ...values] : []),
      ].forEach((v) => cents(decimal(v)));
      lock.current = true;
      setBusy(true);
      await pricingApi.save(branchId, product.id, {
        ...form,
        price: decimal(form.price),
        minimum: form.variable ? decimal(form.minimum ?? "") : null,
        maximum: form.variable ? decimal(form.maximum ?? "") : null,
        quickPrices: values,
      });
      navigate(`/productos/${product.id}`);
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <form className="panel editor-form" onSubmit={(e) => void submit(e)}>
      <fieldset disabled={busy}>
        <legend className="sr-only">Precio del producto</legend>
        <h2>{product.name}</h2>
        <p className="notice">
          Precio para {branchName}. Las ventas anteriores conservarán el importe
          cobrado.
        </p>
        <div className="field">
          <label htmlFor="pricing-mode">¿Cómo se cobra este producto?</label>
          <select
            id="pricing-mode"
            value={form.variable ? "range" : "fixed"}
            onChange={(e) =>
              setForm({ ...form, variable: e.target.value === "range" })
            }
          >
            <option value="fixed">Siempre el mismo precio</option>
            <option value="range">Elegir un precio dentro de un rango</option>
          </select>
        </div>
        {form.variable ? (
          <>
            <div className="field">
              <label htmlFor="pricing-min">Precio mínimo (Bs)</label>
              <input
                id="pricing-min"
                required
                inputMode="decimal"
                value={form.minimum ?? ""}
                onChange={(e) => setForm({ ...form, minimum: e.target.value })}
              />
            </div>
            <div className="field">
              <label htmlFor="pricing-max">Precio máximo (Bs)</label>
              <input
                id="pricing-max"
                required
                inputMode="decimal"
                value={form.maximum ?? ""}
                onChange={(e) => setForm({ ...form, maximum: e.target.value })}
              />
            </div>
            <div className="field">
              <label htmlFor="pricing-quick">
                Botones de precio para la caja (Bs)
              </label>
              <input
                id="pricing-quick"
                required
                placeholder="Ej.: 80; 85"
                value={quick}
                onChange={(e) => setQuick(e.target.value)}
                aria-describedby="pricing-quick-help"
              />
              <p id="pricing-quick-help" className="field-help">
                Separa los importes con punto y coma. Hasta ocho botones;
                también se permitirá escribir otro importe dentro del rango.
              </p>
            </div>
          </>
        ) : (
          <div className="field">
            <label htmlFor="sale-price">Precio de venta (Bs)</label>
            <input
              id="sale-price"
              required
              inputMode="decimal"
              value={form.price}
              onChange={(e) => setForm({ ...form, price: e.target.value })}
            />
          </div>
        )}
        <label className="check-field">
          <input
            type="checkbox"
            checked={form.offered}
            onChange={(e) => setForm({ ...form, offered: e.target.checked })}
          />
          Ofrecer en esta sucursal
        </label>
        <ErrorNotice error={error} />
        <div className="form-actions">
          <button className="button button-primary">
            {busy ? "Guardando…" : "Guardar precio"}
          </button>
          <Link className="button button-quiet" to={`/productos/${product.id}`}>
            Volver
          </Link>
        </div>
      </fieldset>
    </form>
  );
}
export function ProductPricingForm({ product }: { product: Product }) {
  const { branchId } = useCatalog();
  const load = useCallback(
    () => pricingApi.get(branchId, product.id),
    [branchId, product.id],
  );
  const r = useResource(`${branchId}|${product.id}`, load);
  return r.data ? (
    <Editor
      key={`${product.id}|${r.data.revision}`}
      product={product}
      initial={r.data}
    />
  ) : (
    <Pending error={r.error} retry={r.reload} />
  );
}
