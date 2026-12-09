import { Minus, Plus, ShoppingBasket, Trash2 } from "lucide-react";
import { amount, bolivianos, cents } from "../../shared/exact";
import { BasketLine, Modality, basketKey } from "./types";

export function OrderBasket({
  lines,
  modality,
  busy,
  onModality,
  onCount,
  onFinish,
  finishLabel,
  finishDisabled = false,
  onOption,
  onSplit,
  onEdit,
}: {
  lines: BasketLine[];
  modality: Modality;
  busy: boolean;
  onModality: (value: Modality) => void;
  onCount: (id: string, count: number) => void;
  onFinish: () => void;
  finishLabel: string;
  finishDisabled?: boolean;
  onOption?: (line: string, option: string) => void;
  onSplit?: (line: string) => void;
  onEdit?: (line: string) => void;
}) {
  const total = amount(
    lines.reduce(
      (sum, line) => sum + cents(line.product.price) * BigInt(line.count),
      0n,
    ),
  );
  return (
    <aside className="counter-basket" aria-labelledby="basket-title">
      <h2 id="basket-title">
        <ShoppingBasket aria-hidden="true" />
        Pedido actual
      </h2>
      <fieldset className="counter-modality" disabled={busy}>
        <legend>¿Dónde se sirve?</legend>
        <label>
          <input
            type="radio"
            name="modality"
            checked={modality === "PARA_LLEVAR"}
            onChange={() => onModality("PARA_LLEVAR")}
          />
          Para llevar
        </label>
        <label>
          <input
            type="radio"
            name="modality"
            checked={modality === "SALON"}
            onChange={() => onModality("SALON")}
          />
          En el local
        </label>
      </fieldset>
      {lines.length === 0 ? (
        <div className="counter-basket-empty">
          <ShoppingBasket aria-hidden="true" />
          <p>Toca un producto para agregarlo al pedido.</p>
        </div>
      ) : (
        <ul className="counter-basket-lines">
          {lines.map((line) => {
            const { product, count } = line;
            const key = basketKey(line);
            return (
              <li key={key}>
                <div className="counter-line-top">
                  <strong>{product.name}</strong>
                  <span>
                    {bolivianos(amount(cents(product.price) * BigInt(count)))}
                  </span>
                </div>
                <div className="counter-line-bottom">
                  <div className="counter-quantity">
                    <button
                      type="button"
                      disabled={busy}
                      onClick={() => onCount(key, count - 1)}
                      aria-label={`Quitar uno de ${product.name}`}
                    >
                      <Minus aria-hidden="true" />
                    </button>
                    <output aria-label={`Cantidad de ${product.name}`}>
                      {count}
                    </output>
                    <button
                      type="button"
                      disabled={busy || count >= 99}
                      onClick={() => onCount(key, count + 1)}
                      aria-label={`Agregar uno de ${product.name}`}
                    >
                      <Plus aria-hidden="true" />
                    </button>
                  </div>
                  <button
                    type="button"
                    className="counter-remove"
                    disabled={busy}
                    onClick={() => onCount(key, 0)}
                    aria-label={`Quitar ${product.name} del pedido`}
                  >
                    <Trash2 aria-hidden="true" />
                    <span>Quitar</span>
                  </button>
                </div>
                {onEdit ? (
                  <div className="counter-line-options">
                    {!!line.optionIds?.length && (
                      <p>
                        {line.optionIds
                          .map((id) =>
                            product.options?.find((o) => o.id === id),
                          )
                          .filter(Boolean)
                          .map((o) => o!.name)
                          .join(" · ")}
                      </p>
                    )}
                    {product.pricing?.variable && (
                      <p>{bolivianos(product.price)} por unidad</p>
                    )}
                    <button
                      type="button"
                      className="button button-outline"
                      disabled={busy}
                      onClick={() => onEdit(key)}
                    >
                      {product.options?.length || product.pricing?.variable
                        ? `Modificar opciones de ${product.name}`
                        : `Revisar producto ${product.name}`}
                    </button>
                    {count > 1 && onSplit && (
                      <button
                        type="button"
                        className="button button-quiet"
                        disabled={busy}
                        onClick={() => onSplit(key)}
                      >
                        Separar una unidad
                      </button>
                    )}
                  </div>
                ) : (
                  !!product.options?.length && (
                    <div
                      className="counter-line-options"
                      role="group"
                      aria-label={`Preferencias para ${product.name}`}
                    >
                      <p>Preferencias (opcional)</p>
                      {product.options.map((option) => (
                        <button
                          key={option.id}
                          type="button"
                          className="button button-outline"
                          disabled={busy}
                          aria-pressed={
                            line.optionIds?.includes(option.id) ?? false
                          }
                          onClick={() => onOption?.(key, option.id)}
                        >
                          {option.name}
                        </button>
                      ))}
                      {count > 1 && onSplit && (
                        <button
                          className="button button-quiet"
                          type="button"
                          disabled={busy}
                          onClick={() => onSplit(key)}
                        >
                          Separar una unidad
                        </button>
                      )}
                    </div>
                  )
                )}
              </li>
            );
          })}
        </ul>
      )}
      <div className="counter-total" aria-live="polite">
        <span>Total del pedido</span>
        <strong>{bolivianos(total)}</strong>
      </div>
      <button
        className="button button-primary counter-finish"
        disabled={busy || finishDisabled || lines.length === 0}
        onClick={onFinish}
      >
        {busy ? "Comprobando…" : finishLabel}
      </button>
      <p className="counter-basket-help">
        Comprueba los productos y las cantidades antes de finalizar.
      </p>
    </aside>
  );
}
