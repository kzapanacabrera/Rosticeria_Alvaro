import { FormEvent, useEffect, useRef, useState } from "react";
import { Check } from "lucide-react";
import { amount, bolivianos, cents } from "../../shared/exact";
import { ErrorNotice } from "../../shared/ui/Feedback";
import { BasketLine, MenuProduct, ProductOption } from "./types";
import "./order-config.css";
export function ConfigureOrderDialog({
  product,
  line,
  close,
  save,
}: {
  product: MenuProduct;
  line?: BasketLine;
  close: () => void;
  save: (ids: string[], price: string) => void;
}) {
  const dialog = useRef<HTMLDialogElement>(null);
  const options =
    product.choices?.enabled === false ? [] : (product.options ?? []);
  const [selected, setSelected] = useState(
    (line?.optionIds ?? []).filter((id) => options.some((o) => o.id === id)),
  );
  const [price, setPrice] = useState(
      product.pricing?.variable ? (line?.product.price ?? "") : product.price,
    ),
    [other, setOther] = useState(
      Boolean(
        line &&
          product.pricing?.variable &&
          !product.pricing.quickPrices.some((p) => p === line.product.price),
      ),
    ),
    [error, setError] = useState("");
  useEffect(() => {
    const el = dialog.current;
    el?.showModal();
    return () => el?.close();
  }, []);
  function choose(option: ProductOption) {
    setError("");
    if (selected.includes(option.id)) {
      setSelected(selected.filter((id) => id !== option.id));
      return;
    }
    const group = product.choices?.groups.find((g) => g.id === option.groupId);
    let next = selected;
    if (group?.maximum === 1)
      next = next.filter(
        (id) => options.find((o) => o.id === id)?.groupId !== group.id,
      );
    else if (
      group &&
      selected.filter(
        (id) => options.find((o) => o.id === id)?.groupId === group.id,
      ).length >= group.maximum
    ) {
      setError(
        `Puedes elegir hasta ${group.maximum} respuestas en ${group.name}.`,
      );
      return;
    }
    if (option.exclusiveGroup)
      next = next.filter(
        (id) =>
          options.find((o) => o.id === id)?.exclusiveGroup !==
          option.exclusiveGroup,
      );
    setSelected([...next, option.id]);
  }
  function submit(e: FormEvent) {
    e.preventDefault();
    try {
      for (const group of product.choices?.enabled === false
        ? []
        : (product.choices?.groups ?? [])) {
        const n = selected.filter(
          (id) => options.find((o) => o.id === id)?.groupId === group.id,
        ).length;
        if (n < group.minimum || n > group.maximum)
          throw new Error(
            `Completa ${group.name}: ${group.maximum === 1 ? "elige una respuesta" : `elige entre ${group.minimum} y ${group.maximum}`}.`,
          );
      }
      const value = cents(price.trim().replace(",", "."));
      if (value <= 0n) throw new Error("Elige el precio del producto.");
      if (
        product.pricing?.variable &&
        (value < cents(product.pricing.minimum!) ||
          value > cents(product.pricing.maximum!))
      )
        throw new Error("El precio debe estar dentro del rango indicado.");
      save(selected, amount(value));
    } catch (e) {
      setError(
        e instanceof Error ? e.message : "Revisa las opciones y el precio.",
      );
    }
  }
  function buttons(items: ProductOption[]) {
    return (
      <div className="choice-buttons">
        {items.map((o) => (
          <button
            key={o.id}
            type="button"
            className="button button-outline"
            aria-pressed={selected.includes(o.id)}
            onClick={() => choose(o)}
          >
            {selected.includes(o.id) && <Check aria-hidden="true" />}
            {o.name}
          </button>
        ))}
      </div>
    );
  }
  const grouped = (
    product.choices?.enabled === false ? [] : (product.choices?.groups ?? [])
  ).filter((g) => options.some((o) => o.groupId === g.id));
  return (
    <dialog
      ref={dialog}
      className="counter-panel counter-dialog order-config-dialog"
      aria-labelledby="configure-order-title"
      onCancel={(e) => {
        e.preventDefault();
        close();
      }}
    >
      <form onSubmit={submit}>
        <h2 id="configure-order-title">{product.name}</h2>
        <p>
          {line
            ? `Modificar ${line.count} ${line.count === 1 ? "unidad" : "unidades con las mismas opciones"}`
            : "Elige cómo lo quiere el cliente"}
        </p>
        {grouped.map((g) => (
          <fieldset key={g.id}>
            <legend>
              {g.name} {g.minimum > 0 ? "(obligatorio)" : "(opcional)"}
            </legend>
            {g.maximum > 1 && <p>Hasta {g.maximum} respuestas.</p>}
            {buttons(options.filter((o) => o.groupId === g.id))}
          </fieldset>
        ))}
        {options.some((o) => !o.groupId) && (
          <fieldset>
            <legend>Otras indicaciones (opcional)</legend>
            {buttons(options.filter((o) => !o.groupId))}
          </fieldset>
        )}
        {product.pricing?.variable && (
          <fieldset>
            <legend>¿A qué precio se vende?</legend>
            <p>
              Desde {bolivianos(product.pricing.minimum!)} hasta{" "}
              {bolivianos(product.pricing.maximum!)}.
            </p>
            <div className="choice-buttons">
              {product.pricing.quickPrices.map((p) => (
                <button
                  key={p}
                  type="button"
                  className="button button-outline"
                  aria-pressed={!other && price === p}
                  onClick={() => {
                    setPrice(p);
                    setOther(false);
                    setError("");
                  }}
                >
                  {bolivianos(p)}
                </button>
              ))}
              <button
                type="button"
                className="button button-outline"
                aria-pressed={other}
                onClick={() => {
                  setOther(true);
                  setPrice("");
                }}
              >
                Otro importe
              </button>
            </div>
            {other && (
              <div className="field">
                <label htmlFor="chosen-product-price">
                  Precio elegido (Bs)
                </label>
                <input
                  id="chosen-product-price"
                  required
                  inputMode="decimal"
                  value={price}
                  onChange={(e) => setPrice(e.target.value)}
                />
              </div>
            )}
          </fieldset>
        )}
        {!product.pricing?.variable && (
          <p>Precio actual: {bolivianos(product.price)}</p>
        )}
        <ErrorNotice error={error} />
        <p className="field-help">
          Las especificaciones quedan en el pedido y no se imprimen en el ticket
          del cliente.
        </p>
        <div className="form-actions">
          <button className="button button-primary">
            {line ? "Guardar cambios" : "Agregar al pedido"}
          </button>
          <button
            type="button"
            className="button button-outline"
            onClick={close}
          >
            Cancelar
          </button>
        </div>
      </form>
    </dialog>
  );
}
